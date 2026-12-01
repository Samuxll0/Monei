package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.monei.AbstractIntegrationTest;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.ForgotPasswordRequest;
import com.monei.auth.dto.LoginRequest;
import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.ResetPasswordRequest;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.mail.EmailMessage;
import com.monei.common.mail.EmailSender;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.users.User;
import com.monei.users.UserMeResponse;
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
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@Import(PasswordResetIT.TestSupportConfig.class)
class PasswordResetIT extends AbstractIntegrationTest {

    private static final Instant INITIAL_INSTANT = Instant.parse("2026-12-01T12:00:00Z");
    private static final Pattern TOKEN_URL_PATTERN = Pattern.compile("token=([^\\s\"<]+)");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordResetTokenRepository passwordResetTokenRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private VerificationTokenGenerator tokenGenerator;

    @Autowired
    private PendingUserCleanupJob cleanupJob;

    @Autowired
    private PasswordEncoder passwordEncoder;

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
        jdbcTemplate.execute("DELETE FROM password_reset_tokens");
        jdbcTemplate.execute("DELETE FROM refresh_tokens");
        jdbcTemplate.execute("DELETE FROM email_verification_tokens");
        jdbcTemplate.execute("DELETE FROM users");
        rateLimiter.clear();
        fakeEmailSender.reset();
        mutableClock.setInstant(INITIAL_INSTANT);
        verifiedListener.reset();
    }

    @Test
    void fullResetFlowUpdatesPasswordRevokesAllSessionsAndAllowsLoginWithNewPassword() {
        User user = createUser("Ana Gómez", "ana@mail.com", "ClaveVieja123", true);
        String cookieSession1 = loginAndExtractRefreshCookie("ana@mail.com", "ClaveVieja123");
        String cookieSession2 = loginAndExtractRefreshCookie("ana@mail.com", "ClaveVieja123");

        ResponseEntity<MessageResponse> forgotResponse = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("  ANA@Mail.com "),
                MessageResponse.class);

        assertThat(forgotResponse.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(forgotResponse.getBody()).isNotNull();

        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);
        EmailMessage sent = fakeEmailSender.getSentMessages().get(0);
        assertThat(sent.to()).isEqualTo("ana@mail.com");
        assertThat(sent.htmlBody()).contains("http://localhost:5173/restablecer?token=");
        assertThat(sent.textBody()).contains("http://localhost:5173/restablecer?token=");

        String rawToken = extractTokenFromMessage(sent);
        PasswordResetToken storedToken = passwordResetTokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(rawToken))
                .orElseThrow();
        assertThat(storedToken.getTokenHash()).isNotEqualTo(rawToken);
        assertThat(storedToken.getUserId()).isEqualTo(user.getId());

        ResponseEntity<MessageResponse> resetResponse = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(rawToken, "ClaveNuevaSegura456"),
                MessageResponse.class);
        assertThat(resetResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

        PasswordResetToken usedToken = passwordResetTokenRepository.findById(storedToken.getId()).orElseThrow();
        assertThat(usedToken.isUsed()).isTrue();

        // Las sesiones anteriores quedan todas revocadas.
        assertThat(postRefreshWithCookie(cookieSession1).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(postRefreshWithCookie(cookieSession2).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refreshTokenRepository.findAll()).allSatisfy(token -> assertThat(token.isRevoked()).isTrue());

        // La clave anterior ya no sirve; la nueva sí.
        ResponseEntity<ApiErrorResponse> oldLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveVieja123"),
                ApiErrorResponse.class);
        assertThat(oldLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<AccessTokenResponse> newLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveNuevaSegura456"),
                AccessTokenResponse.class);
        assertThat(newLogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(newLogin.getBody()).isNotNull();
        assertThat(newLogin.getBody().accessToken()).isNotBlank();
    }

    @Test
    void rejectsReusedExpiredAndTamperedResetTokens() {
        createUser("Ana Gómez", "ana@mail.com", "ClaveVieja123", true);

        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);
        String token1 = extractTokenFromMessage(fakeEmailSender.getSentMessages().get(0));

        // Token alterado -> 400 RESET_TOKEN_INVALID
        ResponseEntity<ApiErrorResponse> tampered = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(token1 + "alterado", "ClaveNueva123"),
                ApiErrorResponse.class);
        assertThat(tampered.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(tampered.getBody().code()).isEqualTo("RESET_TOKEN_INVALID");

        // Uso válido una vez y reuso rechazado
        assertThat(restTemplate.postForEntity(
                        "/api/v1/auth/reset-password",
                        new ResetPasswordRequest(token1, "ClaveNueva123"),
                        MessageResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<ApiErrorResponse> reused = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(token1, "OtraClave456"),
                ApiErrorResponse.class);
        assertThat(reused.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(reused.getBody().code()).isEqualTo("RESET_TOKEN_INVALID");

        // Segundo token vencido a los 31 minutos
        mutableClock.advance(Duration.ofSeconds(61));
        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 2);
        String token2 = extractTokenFromMessage(fakeEmailSender.getSentMessages().get(1));

        mutableClock.advance(Duration.ofMinutes(31));
        ResponseEntity<ApiErrorResponse> expired = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(token2, "OtraClave789"),
                ApiErrorResponse.class);
        assertThat(expired.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(expired.getBody().code()).isEqualTo("RESET_TOKEN_INVALID");
    }

    @Test
    void unknownEmailReturnsIdentical202WithoutSendingEmail() {
        createUser("Ana Gómez", "ana@mail.com", "ClaveVieja123", true);

        ResponseEntity<MessageResponse> known = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);

        ResponseEntity<MessageResponse> unknown = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("noexiste@mail.com"),
                MessageResponse.class);

        assertThat(unknown.getStatusCode()).isEqualTo(known.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(unknown.getBody().message()).isEqualTo(known.getBody().message());
        assertThat(fakeEmailSender.getSentMessages()).hasSize(1);
    }

    @Test
    void requestingNewResetTokenInvalidatesPreviousOne() {
        createUser("Ana Gómez", "ana@mail.com", "ClaveVieja123", true);

        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);
        String firstToken = extractTokenFromMessage(fakeEmailSender.getSentMessages().get(0));

        mutableClock.advance(Duration.ofSeconds(61));

        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 2);
        String secondToken = extractTokenFromMessage(fakeEmailSender.getSentMessages().get(1));

        ResponseEntity<ApiErrorResponse> firstAttempt = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(firstToken, "ClaveNueva123"),
                ApiErrorResponse.class);
        assertThat(firstAttempt.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(firstAttempt.getBody().code()).isEqualTo("RESET_TOKEN_INVALID");

        ResponseEntity<MessageResponse> secondAttempt = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(secondToken, "ClaveNueva123"),
                MessageResponse.class);
        assertThat(secondAttempt.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void enforcesCooldownDailyAndIpLimitsResponding202WithoutSending() {
        createUser("Ana Gómez", "ana@mail.com", "ClaveVieja123", true);

        // 1º envío
        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);

        // Antes de 60 s responde 202 pero no envía
        mutableClock.advance(Duration.ofSeconds(30));
        ResponseEntity<MessageResponse> cooldownBlocked = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        assertThat(cooldownBlocked.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(fakeEmailSender.getSentMessages()).hasSize(1);

        // Hasta completar 5 envíos diarios separados por > 60 s
        for (int i = 2; i <= 5; i++) {
            mutableClock.advance(Duration.ofSeconds(61));
            int expectedCount = i;
            assertThat(restTemplate.postForEntity(
                            "/api/v1/auth/forgot-password",
                            new ForgotPasswordRequest("ana@mail.com"),
                            MessageResponse.class)
                    .getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == expectedCount);
        }

        // 6º intento en el mismo día -> 202 sin enviar
        mutableClock.advance(Duration.ofSeconds(61));
        ResponseEntity<MessageResponse> dailyBlocked = restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("ana@mail.com"),
                MessageResponse.class);
        assertThat(dailyBlocked.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        assertThat(fakeEmailSender.getSentMessages()).hasSize(5);

        // Límite por IP: 10 por hora desde la misma IP, 11º responde 202 sin enviar
        rateLimiter.clear();
        fakeEmailSender.reset();
        HttpHeaders ipHeaders = new HttpHeaders();
        ipHeaders.set("X-Forwarded-For", "203.0.113.88");

        for (int i = 1; i <= 11; i++) {
            String email = "ipuser" + i + "@mail.com";
            createUser("User " + i, email, "ClaveSegura123", true);
            ResponseEntity<MessageResponse> response = restTemplate.postForEntity(
                    "/api/v1/auth/forgot-password",
                    new HttpEntity<>(new ForgotPasswordRequest(email), ipHeaders),
                    MessageResponse.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
            if (i <= 10) {
                int expected = i;
                await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == expected);
            }
        }
        assertThat(fakeEmailSender.getSentMessages()).hasSize(10);
    }

    @Test
    void pendingUserBecomesActiveAndPublishesUserVerifiedEventOnPasswordReset() {
        User pending = createUser("Pendiente", "pendiente@mail.com", "ClaveVieja123", false);

        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("pendiente@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);
        String token = extractTokenFromMessage(fakeEmailSender.getSentMessages().get(0));

        ResponseEntity<MessageResponse> resetResponse = restTemplate.postForEntity(
                "/api/v1/auth/reset-password",
                new ResetPasswordRequest(token, "ClaveActiva999"),
                MessageResponse.class);
        assertThat(resetResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

        User activated = userRepository.findById(pending.getId()).orElseThrow();
        assertThat(activated.getStatus()).isEqualTo(UserStatus.ACTIVE);
        assertThat(activated.getEmailVerifiedAt()).isNotNull();
        assertThat(verifiedListener.getEvents())
                .containsExactly(new UserVerifiedEvent(pending.getId(), "pendiente@mail.com"));

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("pendiente@mail.com", "ClaveActiva999"),
                AccessTokenResponse.class);
        assertThat(loginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void cleanupJobDeletesExpiredPendingUserAndItsPasswordResetTokens() {
        User pending = createUser("Vieja Pendiente", "vieja@mail.com", "ClaveVieja123", false);

        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("vieja@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);
        assertThat(passwordResetTokenRepository.count()).isEqualTo(1);

        mutableClock.advance(Duration.ofDays(7).plusMinutes(1));
        int deletedUsers = cleanupJob.deleteExpiredPendingUsers();

        assertThat(deletedUsers).isEqualTo(1);
        assertThat(userRepository.findById(pending.getId())).isEmpty();
        assertThat(passwordResetTokenRepository.count()).isZero();
    }

    @Test
    void twoUsersIsolationResettingPasswordForUserADoesNotAffectUserB() {
        createUser("Usuario Uno", "uno@mail.com", "ClaveUno123", true);
        createUser("Usuario Dos", "dos@mail.com", "ClaveDos123", true);

        String cookieA = loginAndExtractRefreshCookie("uno@mail.com", "ClaveUno123");
        String cookieB = loginAndExtractRefreshCookie("dos@mail.com", "ClaveDos123");

        restTemplate.postForEntity(
                "/api/v1/auth/forgot-password",
                new ForgotPasswordRequest("uno@mail.com"),
                MessageResponse.class);
        await().atMost(Duration.ofSeconds(5)).until(() -> fakeEmailSender.getSentMessages().size() == 1);
        String tokenA = extractTokenFromMessage(fakeEmailSender.getSentMessages().get(0));

        assertThat(restTemplate.postForEntity(
                        "/api/v1/auth/reset-password",
                        new ResetPasswordRequest(tokenA, "ClaveUnoNueva456"),
                        MessageResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        // Sesión de A revocada, sesión y contraseña de B intactas.
        assertThat(postRefreshWithCookie(cookieA).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<AccessTokenResponse> refreshB = postRefreshWithCookie(cookieB);
        assertThat(refreshB.getStatusCode()).isEqualTo(HttpStatus.OK);

        HttpHeaders headersB = new HttpHeaders();
        headersB.setBearerAuth(refreshB.getBody().accessToken());
        ResponseEntity<UserMeResponse> meB = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(headersB),
                UserMeResponse.class);
        assertThat(meB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meB.getBody().email()).isEqualTo("dos@mail.com");
    }

    private User createUser(String name, String email, String rawPassword, boolean active) {
        User user = new User(email, passwordEncoder.encode(rawPassword), name, INITIAL_INSTANT);
        if (active) {
            user.activate(INITIAL_INSTANT);
        }
        return userRepository.save(user);
    }

    private String loginAndExtractRefreshCookie(String email, String password) {
        ResponseEntity<AccessTokenResponse> response = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest(email, password),
                AccessTokenResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        String setCookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull();
        String prefix = RefreshCookieHelper.COOKIE_NAME + "=";
        int start = setCookie.indexOf(prefix) + prefix.length();
        int end = setCookie.indexOf(';', start);
        return end >= 0 ? setCookie.substring(start, end) : setCookie.substring(start);
    }

    private ResponseEntity<AccessTokenResponse> postRefreshWithCookie(String rawCookieValue) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshCookieHelper.COOKIE_NAME + "=" + rawCookieValue);
        return restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(headers),
                AccessTokenResponse.class);
    }

    private String extractTokenFromMessage(EmailMessage message) {
        Matcher matcher = TOKEN_URL_PATTERN.matcher(message.textBody());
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

        @Override
        public void send(EmailMessage message) {
            sentMessages.add(message);
        }

        List<EmailMessage> getSentMessages() {
            return Collections.unmodifiableList(new ArrayList<>(sentMessages));
        }

        void reset() {
            sentMessages.clear();
        }
    }

    static class TestUserVerifiedListener {

        private final CopyOnWriteArrayList<UserVerifiedEvent> events = new CopyOnWriteArrayList<>();

        @EventListener
        public void onUserVerified(UserVerifiedEvent event) {
            events.add(event);
        }

        List<UserVerifiedEvent> getEvents() {
            return List.copyOf(events);
        }

        void reset() {
            events.clear();
        }
    }
}
