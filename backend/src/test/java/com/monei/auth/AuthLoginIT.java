package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractIntegrationTest;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.LoginRequest;
import com.monei.common.error.ApiErrorResponse;
import com.monei.users.User;
import com.monei.users.UserMeResponse;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

@Import(AuthLoginIT.TestClockConfig.class)
class AuthLoginIT extends AbstractIntegrationTest {

    private static final Instant INITIAL_INSTANT = Instant.parse("2026-12-01T12:00:00Z");

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RefreshTokenRepository refreshTokenRepository;

    @Autowired
    private VerificationTokenGenerator tokenGenerator;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MutableClock mutableClock;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM refresh_tokens");
        jdbcTemplate.execute("DELETE FROM email_verification_tokens");
        jdbcTemplate.execute("DELETE FROM users");
        mutableClock.setInstant(INITIAL_INSTANT);
    }

    @Test
    void logsInActiveUserIssuesJwtAndHttpOnlyRefreshCookieAndServesMe() {
        User user = createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpHeaders loginHeaders = new HttpHeaders();
        loginHeaders.set("User-Agent", "MoneiTestBrowser/1.0");
        loginHeaders.set("X-Forwarded-For", "198.51.100.42");

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.exchange(
                "/api/v1/auth/login",
                HttpMethod.POST,
                new HttpEntity<>(new LoginRequest("  ANA@Mail.com ", "ClaveSegura123"), loginHeaders),
                AccessTokenResponse.class);

        assertThat(loginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResponse.getBody()).isNotNull();
        String accessToken = loginResponse.getBody().accessToken();
        assertThat(accessToken).isNotBlank();

        String setCookie = loginResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).isNotNull();
        assertThat(setCookie).contains("refresh_token=");
        assertThat(setCookie).contains("HttpOnly");
        assertThat(setCookie).contains("SameSite=Lax");
        assertThat(setCookie).contains("Path=/api/v1/auth");
        assertThat(setCookie).contains("Max-Age=1209600");

        String rawRefreshToken = extractCookieValue(setCookie);
        assertThat(rawRefreshToken).isNotBlank();

        RefreshToken stored = refreshTokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(rawRefreshToken))
                .orElseThrow();
        assertThat(stored.getUserId()).isEqualTo(user.getId());
        assertThat(stored.getTokenHash()).isNotEqualTo(rawRefreshToken);
        assertThat(stored.getIp()).isEqualTo("198.51.100.0/24");
        assertThat(stored.getUserAgent()).isEqualTo("MoneiTestBrowser/1.0");
        assertThat(stored.getRevokedAt()).isNull();

        HttpHeaders meHeaders = new HttpHeaders();
        meHeaders.setBearerAuth(accessToken);
        ResponseEntity<String> rawMeResponse = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(meHeaders),
                String.class);

        assertThat(rawMeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(rawMeResponse.getBody()).contains("\"email\":\"ana@mail.com\"");
        assertThat(rawMeResponse.getBody()).contains("\"name\":\"Ana Gómez\"");
        assertThat(rawMeResponse.getBody()).contains("\"status\":\"ACTIVE\"");
        assertThat(rawMeResponse.getBody()).doesNotContain("passwordHash");
    }

    @Test
    void returnsIdenticalGenericErrorForWrongPasswordAndNonExistentEmail() {
        createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<ApiErrorResponse> wrongPassword = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveEquivocada999"),
                ApiErrorResponse.class);

        ResponseEntity<ApiErrorResponse> unknownEmail = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("noexiste@mail.com", "ClaveEquivocada999"),
                ApiErrorResponse.class);

        assertThat(wrongPassword.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPassword.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
        assertThat(unknownEmail.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();

        assertThat(wrongPassword.getBody()).isNotNull();
        assertThat(unknownEmail.getBody()).isNotNull();
        assertThat(wrongPassword.getBody().code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(unknownEmail.getBody().code()).isEqualTo("INVALID_CREDENTIALS");
        assertThat(wrongPassword.getBody().message()).isEqualTo(unknownEmail.getBody().message());
    }

    @Test
    void rejectsPendingUserWithForbiddenOnlyWhenPasswordMatches() {
        User pending = new User(
                "pendiente@mail.com",
                passwordEncoder.encode("ClaveSegura123"),
                "Usuario Pendiente",
                INITIAL_INSTANT);
        userRepository.save(pending);

        ResponseEntity<ApiErrorResponse> wrongPass = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("pendiente@mail.com", "ClaveIncorrecta"),
                ApiErrorResponse.class);
        assertThat(wrongPass.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(wrongPass.getBody()).isNotNull();
        assertThat(wrongPass.getBody().code()).isEqualTo("INVALID_CREDENTIALS");

        ResponseEntity<ApiErrorResponse> rightPass = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("pendiente@mail.com", "ClaveSegura123"),
                ApiErrorResponse.class);
        assertThat(rightPass.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(rightPass.getHeaders().get(HttpHeaders.SET_COOKIE)).isNull();
        assertThat(rightPass.getBody()).isNotNull();
        assertThat(rightPass.getBody().code()).isEqualTo("EMAIL_NOT_VERIFIED");
    }

    @Test
    void rotatesRefreshTokenAndRevokesWholeFamilyOnReuse() {
        createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        String firstRefreshToken = extractCookieValue(loginResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE));

        mutableClock.advance(Duration.ofMinutes(5));

        ResponseEntity<AccessTokenResponse> refreshResponse = postRefreshWithCookie(firstRefreshToken, AccessTokenResponse.class);
        assertThat(refreshResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(refreshResponse.getBody()).isNotNull();
        assertThat(refreshResponse.getBody().accessToken()).isNotBlank();

        String secondRefreshToken = extractCookieValue(refreshResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
        assertThat(secondRefreshToken).isNotBlank().isNotEqualTo(firstRefreshToken);

        RefreshToken firstStored = refreshTokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(firstRefreshToken))
                .orElseThrow();
        RefreshToken secondStored = refreshTokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(secondRefreshToken))
                .orElseThrow();

        assertThat(firstStored.isRevoked()).isTrue();
        assertThat(secondStored.isRevoked()).isFalse();
        assertThat(secondStored.getFamilyId()).isEqualTo(firstStored.getFamilyId());

        mutableClock.advance(Duration.ofMinutes(1));

        // Reuso del refresh token ya rotado: debe responder 401 y revocar toda la familia.
        ResponseEntity<ApiErrorResponse> reuseResponse = postRefreshWithCookie(firstRefreshToken, ApiErrorResponse.class);
        assertThat(reuseResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(reuseResponse.getBody()).isNotNull();
        assertThat(reuseResponse.getBody().code()).isEqualTo("INVALID_REFRESH_TOKEN");
        assertThat(reuseResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

        List<RefreshToken> familyTokens = refreshTokenRepository.findByFamilyId(firstStored.getFamilyId());
        assertThat(familyTokens).hasSize(2);
        assertThat(familyTokens).allSatisfy(token -> assertThat(token.isRevoked()).isTrue());

        // El segundo token tampoco debe funcionar después de la revocación familiar.
        ResponseEntity<ApiErrorResponse> compromisedFamilyAttempt = postRefreshWithCookie(secondRefreshToken, ApiErrorResponse.class);
        assertThat(compromisedFamilyAttempt.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void rejectsExpiredOrMissingRefreshTokenAndExpiredAccessToken() {
        createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        String accessToken = loginResponse.getBody().accessToken();
        String refreshToken = extractCookieValue(loginResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE));

        ResponseEntity<ApiErrorResponse> missingCookieResponse = restTemplate.postForEntity(
                "/api/v1/auth/refresh",
                HttpEntity.EMPTY,
                ApiErrorResponse.class);
        assertThat(missingCookieResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(missingCookieResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

        mutableClock.advance(Duration.ofMinutes(16));
        HttpHeaders expiredHeaders = new HttpHeaders();
        expiredHeaders.setBearerAuth(accessToken);
        ResponseEntity<ApiErrorResponse> expiredJwtResponse = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(expiredHeaders),
                ApiErrorResponse.class);
        assertThat(expiredJwtResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(expiredJwtResponse.getBody()).isNotNull();
        assertThat(expiredJwtResponse.getBody().code()).isEqualTo("UNAUTHORIZED");

        mutableClock.advance(Duration.ofDays(15));
        ResponseEntity<ApiErrorResponse> expiredRefreshResponse = postRefreshWithCookie(refreshToken, ApiErrorResponse.class);
        assertThat(expiredRefreshResponse.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(expiredRefreshResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
    }

    @Test
    void isolatesUsersMeBetweenTwoAuthenticatedUsers() {
        createActiveUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        createActiveUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        String tokenUno = restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("uno@mail.com", "ClaveUno123"),
                        AccessTokenResponse.class)
                .getBody()
                .accessToken();

        String tokenDos = restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("dos@mail.com", "ClaveDos123"),
                        AccessTokenResponse.class)
                .getBody()
                .accessToken();

        HttpHeaders headersUno = new HttpHeaders();
        headersUno.setBearerAuth(tokenUno);
        ResponseEntity<UserMeResponse> meUno = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(headersUno),
                UserMeResponse.class);

        HttpHeaders headersDos = new HttpHeaders();
        headersDos.setBearerAuth(tokenDos);
        ResponseEntity<UserMeResponse> meDos = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(headersDos),
                UserMeResponse.class);

        assertThat(meUno.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meUno.getBody().email()).isEqualTo("uno@mail.com");
        assertThat(meUno.getBody().name()).isEqualTo("Usuario Uno");

        assertThat(meDos.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meDos.getBody().email()).isEqualTo("dos@mail.com");
        assertThat(meDos.getBody().name()).isEqualTo("Usuario Dos");
        assertThat(meUno.getBody().id()).isNotEqualTo(meDos.getBody().id());
    }

    private User createActiveUser(String name, String email, String rawPassword) {
        User user = new User(email, passwordEncoder.encode(rawPassword), name, INITIAL_INSTANT);
        user.activate(INITIAL_INSTANT);
        return userRepository.save(user);
    }

    private <T> ResponseEntity<T> postRefreshWithCookie(String rawCookieValue, Class<T> responseType) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshCookieHelper.COOKIE_NAME + "=" + rawCookieValue);
        return restTemplate.exchange(
                "/api/v1/auth/refresh",
                HttpMethod.POST,
                new HttpEntity<>(headers),
                responseType);
    }

    private String extractCookieValue(String setCookieHeader) {
        assertThat(setCookieHeader).isNotNull();
        String prefix = RefreshCookieHelper.COOKIE_NAME + "=";
        int start = setCookieHeader.indexOf(prefix);
        assertThat(start).isGreaterThanOrEqualTo(0);
        int valueStart = start + prefix.length();
        int end = setCookieHeader.indexOf(';', valueStart);
        return end >= 0 ? setCookieHeader.substring(valueStart, end) : setCookieHeader.substring(valueStart);
    }

    @TestConfiguration
    static class TestClockConfig {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(INITIAL_INSTANT);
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
}
