package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.monei.AbstractIntegrationTest;
import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.RegisterRequest;
import com.monei.auth.dto.RegisterResponse;
import com.monei.auth.dto.ResendVerificationRequest;
import com.monei.auth.dto.VerifyEmailRequest;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.mail.EmailMessage;
import com.monei.common.mail.EmailSender;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.common.validation.DnsMxResolver;
import com.monei.common.validation.MxLookupResult;
import com.monei.users.User;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;

@Import(AuthRegistrationIT.TestSupportConfig.class)
class AuthRegistrationIT extends AbstractIntegrationTest {

    private static final Instant INITIAL_INSTANT = Instant.parse("2026-12-01T12:00:00Z");
    private static final Pattern TOKEN_URL_PATTERN = Pattern.compile("token=([^\\s\"<]+)");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private EmailVerificationTokenRepository tokenRepository;

    @Autowired
    private VerificationTokenGenerator tokenGenerator;

    @Autowired
    private PendingUserCleanupJob cleanupJob;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private FakeEmailSender fakeEmailSender;

    @Autowired
    private MutableClock mutableClock;

    @Autowired
    private TestUserVerifiedListener verifiedListener;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM email_verification_tokens");
        jdbcTemplate.execute("DELETE FROM users");
        rateLimiter.clear();
        fakeEmailSender.reset();
        mutableClock.setInstant(INITIAL_INSTANT);
        verifiedListener.reset();
    }

    @Test
    void registersPendingUserHashesPasswordAndSendsVerificationEmail() {
        RegisterRequest request = new RegisterRequest("  Ana Gómez  ", "  Ana@Mail.com ", "ClaveSegura123");

        ResponseEntity<String> rawResponse = restTemplate.postForEntity(
                "/api/v1/auth/register",
                request,
                String.class);

        assertThat(rawResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(rawResponse.getBody()).doesNotContain("passwordHash");
        assertThat(rawResponse.getBody()).doesNotContain("ClaveSegura123");

        User savedUser = userRepository.findByEmail("ana@mail.com").orElseThrow();
        assertThat(savedUser.getName()).isEqualTo("Ana Gómez");
        assertThat(savedUser.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        assertThat(savedUser.getEmailVerifiedAt()).isNull();
        assertThat(savedUser.getPasswordHash()).startsWith("$2");
        assertThat(savedUser.getPasswordHash()).isNotEqualTo("ClaveSegura123");

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));

        EmailMessage sent = fakeEmailSender.getSentMessages().get(0);
        assertThat(sent.to()).isEqualTo("ana@mail.com");
        assertThat(sent.htmlBody()).contains("http://localhost:5173/verificar?token=");
        assertThat(sent.textBody()).contains("http://localhost:5173/verificar?token=");
        assertThat(sent.htmlBody()).doesNotContain("ClaveSegura123");

        String rawToken = extractToken(sent.textBody());
        EmailVerificationToken storedToken = tokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(rawToken))
                .orElseThrow();
        assertThat(storedToken.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(storedToken.getUsedAt()).isNull();
    }

    @Test
    void rejectsDuplicateEmailRegardlessOfCase() {
        ResponseEntity<RegisterResponse> first = postRegister("Ana", "Ana@Mail.com", "ClaveSegura123", "10.0.0.1");
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<ApiErrorResponse> duplicate = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("Otra Ana", "ana@mail.com", "ClaveSegura456"),
                ApiErrorResponse.class);

        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody()).isNotNull();
        assertThat(duplicate.getBody().code()).isEqualTo("EMAIL_ALREADY_REGISTERED");
        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void rejectsInvalidValidationDisposableAndNoMxEmails() {
        ResponseEntity<ApiErrorResponse> shortPassword = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("", "correo-malo", "123"),
                ApiErrorResponse.class);
        assertThat(shortPassword.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(shortPassword.getBody()).isNotNull();
        assertThat(shortPassword.getBody().code()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<ApiErrorResponse> disposable = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("Ana", "ana@mailinator.com", "ClaveSegura123"),
                ApiErrorResponse.class);
        assertThat(disposable.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(disposable.getBody()).isNotNull();
        assertThat(disposable.getBody().code()).isEqualTo("EMAIL_DOMAIN_INVALID");

        ResponseEntity<ApiErrorResponse> noMx = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest("Ana", "ana@sinmx.invalid", "ClaveSegura123"),
                ApiErrorResponse.class);
        assertThat(noMx.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(noMx.getBody()).isNotNull();
        assertThat(noMx.getBody().code()).isEqualTo("EMAIL_DOMAIN_INVALID");
    }

    @Test
    void verifiesEmailPublishesEventAndRejectsSecondUse() {
        postRegister("Ana", "ana@mail.com", "ClaveSegura123", "10.0.0.2");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));

        String token = extractToken(fakeEmailSender.getSentMessages().get(0).textBody());

        ResponseEntity<MessageResponse> verifyResponse = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                MessageResponse.class);

        assertThat(verifyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(verifyResponse.getBody()).isNotNull();
        assertThat(verifyResponse.getBody().message()).contains("Correo verificado");

        User activated = userRepository.findByEmail("ana@mail.com").orElseThrow();
        assertThat(activated.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(activated.getEmailVerifiedAt()).isEqualTo(INITIAL_INSTANT);
        assertThat(verifiedListener.getEvents())
                .containsExactly(new UserVerifiedEvent(activated.getId(), "ana@mail.com"));

        ResponseEntity<ApiErrorResponse> secondUse = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                ApiErrorResponse.class);

        assertThat(secondUse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(secondUse.getBody()).isNotNull();
        assertThat(secondUse.getBody().code()).isEqualTo("VERIFICATION_TOKEN_INVALID");
        assertThat(secondUse.getBody().message()).contains("ya fue usado");
    }

    @Test
    void rollsBackVerificationWhenEventListenerFails() {
        postRegister("Ana", "ana@mail.com", "ClaveSegura123", "10.0.0.3");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));

        String token = extractToken(fakeEmailSender.getSentMessages().get(0).textBody());
        verifiedListener.failNextEvent();

        ResponseEntity<ApiErrorResponse> verifyResponse = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                ApiErrorResponse.class);

        assertThat(verifyResponse.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        User stillPending = userRepository.findByEmail("ana@mail.com").orElseThrow();
        assertThat(stillPending.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        assertThat(stillPending.getEmailVerifiedAt()).isNull();

        EmailVerificationToken stillUnused = tokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(token))
                .orElseThrow();
        assertThat(stillUnused.getUsedAt()).isNull();
    }

    @Test
    void rejectsExpiredAndTamperedTokens() {
        postRegister("Ana", "ana@mail.com", "ClaveSegura123", "10.0.0.4");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));

        String token = extractToken(fakeEmailSender.getSentMessages().get(0).textBody());

        ResponseEntity<ApiErrorResponse> tampered = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token + "alterado"),
                ApiErrorResponse.class);
        assertThat(tampered.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tampered.getBody()).isNotNull();
        assertThat(tampered.getBody().code()).isEqualTo("VERIFICATION_TOKEN_INVALID");

        mutableClock.advance(Duration.ofHours(24).plusMinutes(1));

        ResponseEntity<ApiErrorResponse> expired = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                ApiErrorResponse.class);
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(expired.getBody()).isNotNull();
        assertThat(expired.getBody().code()).isEqualTo("VERIFICATION_TOKEN_INVALID");
        assertThat(expired.getBody().message()).contains("venció");
    }

    @Test
    void resendInvalidatesPreviousTokenEnforcesLimitsAndHidesUnknownEmail() {
        postRegister("Ana", "ana@mail.com", "ClaveSegura123", "10.0.0.5");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));
        String firstToken = extractToken(fakeEmailSender.getSentMessages().get(0).textBody());

        // Reenvío antes de 60 segundos: responde 202 pero no envía otro correo
        ResponseEntity<MessageResponse> tooSoon = restTemplate.postForEntity(
                "/api/v1/auth/resend-verification",
                new ResendVerificationRequest("ana@mail.com"),
                MessageResponse.class);
        assertThat(tooSoon.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(fakeEmailSender.getSentMessages()).hasSize(1);

        // Avanzar 61 segundos para permitir 4 reenvíos más (5 tokens totales en 24h contando el inicial)
        for (int i = 0; i < 4; i++) {
            mutableClock.advance(Duration.ofSeconds(61));
            ResponseEntity<MessageResponse> resend = restTemplate.postForEntity(
                    "/api/v1/auth/resend-verification",
                    new ResendVerificationRequest("ana@mail.com"),
                    MessageResponse.class);
            assertThat(resend.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        }

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(5));

        // El primer token quedó invalidado por el reenvío
        ResponseEntity<ApiErrorResponse> oldTokenResponse = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(firstToken),
                ApiErrorResponse.class);
        assertThat(oldTokenResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        // 6.º token dentro de 24h supera el límite de 5/día: responde 202 sin enviar
        mutableClock.advance(Duration.ofSeconds(61));
        ResponseEntity<MessageResponse> dailyLimit = restTemplate.postForEntity(
                "/api/v1/auth/resend-verification",
                new ResendVerificationRequest("ana@mail.com"),
                MessageResponse.class);
        assertThat(dailyLimit.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(fakeEmailSender.getSentMessages()).hasSize(5);

        // Correo inexistente recibe respuesta idéntica y no envía correo
        ResponseEntity<MessageResponse> unknown = restTemplate.postForEntity(
                "/api/v1/auth/resend-verification",
                new ResendVerificationRequest("nadie@mail.com"),
                MessageResponse.class);
        assertThat(unknown.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(unknown.getBody()).isEqualTo(dailyLimit.getBody());
        assertThat(fakeEmailSender.getSentMessages()).hasSize(5);

        // El último token válido sí verifica la cuenta
        String latestToken = extractToken(fakeEmailSender.getSentMessages().get(4).textBody());
        ResponseEntity<MessageResponse> verified = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(latestToken),
                MessageResponse.class);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void emailProviderFailureRetriesWithoutReturning500AndAllowsResend() {
        fakeEmailSender.failNextAttempts(3);

        ResponseEntity<RegisterResponse> response = postRegister("Ana", "ana@mail.com", "ClaveSegura123", "10.0.0.6");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(userRepository.findByEmail("ana@mail.com")).isPresent();

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getAttemptCount()).isEqualTo(3));
        assertThat(fakeEmailSender.getSentMessages()).isEmpty();

        mutableClock.advance(Duration.ofSeconds(61));
        ResponseEntity<MessageResponse> resend = restTemplate.postForEntity(
                "/api/v1/auth/resend-verification",
                new ResendVerificationRequest("ana@mail.com"),
                MessageResponse.class);
        assertThat(resend.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));
    }

    @Test
    void cleanupJobDeletesExpiredPendingAccountsAndFreesEmail() {
        postRegister("Pendiente Vieja", "vieja@mail.com", "ClaveSegura123", "10.0.0.7");
        postRegister("Activa", "activa@mail.com", "ClaveSegura123", "10.0.0.8");
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(2));

        String activeToken = fakeEmailSender.getSentMessages().stream()
                .filter(m -> m.to().equals("activa@mail.com"))
                .map(m -> extractToken(m.textBody()))
                .findFirst()
                .orElseThrow();
        restTemplate.postForEntity("/api/v1/auth/verify-email", new VerifyEmailRequest(activeToken), MessageResponse.class);

        mutableClock.advance(Duration.ofDays(7).plusMinutes(1));
        postRegister("Pendiente Reciente", "reciente@mail.com", "ClaveSegura123", "10.0.0.9");

        int deleted = cleanupJob.deleteExpiredPendingUsers();

        assertThat(deleted).isEqualTo(1);
        assertThat(userRepository.findByEmail("vieja@mail.com")).isEmpty();
        assertThat(userRepository.findByEmail("activa@mail.com")).isPresent();
        assertThat(userRepository.findByEmail("reciente@mail.com")).isPresent();

        ResponseEntity<RegisterResponse> reRegistered = postRegister("Nueva Vieja", "vieja@mail.com", "ClaveSegura123", "10.0.0.10");
        assertThat(reRegistered.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    @Test
    void concurrentRegistrationsWithSameEmailLeaveSingleUser() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch startGate = new CountDownLatch(1);
        try {
            Future<ResponseEntity<String>> f1 = pool.submit(() -> {
                startGate.await();
                return postRegisterRaw("Ana 1", "concurrente@mail.com", "ClaveSegura123", "10.0.1.1");
            });
            Future<ResponseEntity<String>> f2 = pool.submit(() -> {
                startGate.await();
                return postRegisterRaw("Ana 2", "CONCURRENTE@mail.com", "ClaveSegura123", "10.0.1.2");
            });
            startGate.countDown();

            List<HttpStatus> statuses = List.of(
                    HttpStatus.valueOf(f1.get().getStatusCode().value()),
                    HttpStatus.valueOf(f2.get().getStatusCode().value()));

            assertThat(statuses).containsExactlyInAnyOrder(HttpStatus.CREATED, HttpStatus.CONFLICT);
            assertThat(userRepository.count()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void rateLimitsRegistrationAfterTenRequestsFromSameIp() {
        for (int i = 0; i < 10; i++) {
            ResponseEntity<RegisterResponse> ok = postRegister(
                    "Usuario " + i,
                    "user" + i + "@mail.com",
                    "ClaveSegura123",
                    "198.51.100.10");
            assertThat(ok.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", "198.51.100.10");
        ResponseEntity<ApiErrorResponse> limited = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new HttpEntity<>(new RegisterRequest("Usuario 11", "user11@mail.com", "ClaveSegura123"), headers),
                ApiErrorResponse.class);

        assertThat(limited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(limited.getBody()).isNotNull();
        assertThat(limited.getBody().code()).isEqualTo("TOO_MANY_REQUESTS");
    }

    private ResponseEntity<RegisterResponse> postRegister(String name, String email, String password, String ip) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", ip);
        return restTemplate.postForEntity(
                "/api/v1/auth/register",
                new HttpEntity<>(new RegisterRequest(name, email, password), headers),
                RegisterResponse.class);
    }

    private ResponseEntity<String> postRegisterRaw(String name, String email, String password, String ip) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-Forwarded-For", ip);
        return restTemplate.postForEntity(
                "/api/v1/auth/register",
                new HttpEntity<>(new RegisterRequest(name, email, password), headers),
                String.class);
    }

    private String extractToken(String text) {
        Matcher matcher = TOKEN_URL_PATTERN.matcher(text);
        assertThat(matcher.find()).isTrue();
        return URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
    }

    @TestConfiguration
    static class TestSupportConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(INITIAL_INSTANT);
        }

        @Bean
        @Primary
        FakeEmailSender fakeEmailSender() {
            return new FakeEmailSender();
        }

        @Bean
        @Primary
        DnsMxResolver stubDnsMxResolver() {
            return domain -> "sinmx.invalid".equalsIgnoreCase(domain)
                    ? MxLookupResult.NO_MX
                    : MxLookupResult.VALID;
        }

        @Bean
        TestUserVerifiedListener testUserVerifiedListener() {
            return new TestUserVerifiedListener();
        }
    }

    static class MutableClock extends Clock {

        private Instant current;

        MutableClock(Instant initial) {
            this.current = initial;
        }

        void setInstant(Instant instant) {
            this.current = instant;
        }

        void advance(Duration duration) {
            this.current = this.current.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }

    static class FakeEmailSender implements EmailSender {

        private final CopyOnWriteArrayList<EmailMessage> sentMessages = new CopyOnWriteArrayList<>();
        private final AtomicInteger failuresRemaining = new AtomicInteger(0);
        private final AtomicInteger attemptCount = new AtomicInteger(0);

        @Override
        public void send(EmailMessage message) {
            attemptCount.incrementAndGet();
            if (failuresRemaining.getAndUpdate(v -> Math.max(0, v - 1)) > 0) {
                throw new IllegalStateException("Fallo simulado de proveedor SMTP");
            }
            sentMessages.add(message);
        }

        void failNextAttempts(int count) {
            failuresRemaining.set(count);
        }

        List<EmailMessage> getSentMessages() {
            return Collections.unmodifiableList(new ArrayList<>(sentMessages));
        }

        int getAttemptCount() {
            return attemptCount.get();
        }

        void reset() {
            sentMessages.clear();
            failuresRemaining.set(0);
            attemptCount.set(0);
        }
    }

    static class TestUserVerifiedListener {

        private final CopyOnWriteArrayList<UserVerifiedEvent> events = new CopyOnWriteArrayList<>();
        private final AtomicBoolean shouldFail = new AtomicBoolean(false);

        @EventListener
        public void onUserVerified(UserVerifiedEvent event) {
            if (shouldFail.getAndSet(false)) {
                throw new IllegalStateException("Fallo simulado de listener post-verificación");
            }
            events.add(event);
        }

        void failNextEvent() {
            shouldFail.set(true);
        }

        List<UserVerifiedEvent> getEvents() {
            return List.copyOf(events);
        }

        void reset() {
            events.clear();
            shouldFail.set(false);
        }
    }
}
