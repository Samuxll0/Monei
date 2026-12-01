package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractIntegrationTest;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.LoginRequest;
import com.monei.common.error.ApiErrorResponse;
import com.monei.users.User;
import com.monei.users.UserMeResponse;
import com.monei.users.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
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

@Import(AuthLogoutIT.TestClockConfig.class)
class AuthLogoutIT extends AbstractIntegrationTest {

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

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("DELETE FROM refresh_tokens");
        jdbcTemplate.execute("DELETE FROM email_verification_tokens");
        jdbcTemplate.execute("DELETE FROM users");
    }

    @Test
    void logoutRevokesRefreshTokenClearsCookieAndSubsequentRefreshFails() {
        createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        String rawRefreshToken = extractCookieValue(loginResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE));

        ResponseEntity<Void> logoutResponse = postLogoutWithCookie(rawRefreshToken);

        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        String clearedCookie = logoutResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(clearedCookie).isNotNull();
        assertThat(clearedCookie).contains("refresh_token=");
        assertThat(clearedCookie).contains("Max-Age=0");
        assertThat(clearedCookie).contains("HttpOnly");
        assertThat(clearedCookie).contains("SameSite=Lax");
        assertThat(clearedCookie).contains("Path=/api/v1/auth");

        RefreshToken stored = refreshTokenRepository
                .findByTokenHash(tokenGenerator.sha256Hex(rawRefreshToken))
                .orElseThrow();
        assertThat(stored.isRevoked()).isTrue();
        assertThat(stored.getRevokedAt()).isNotNull();

        ResponseEntity<ApiErrorResponse> refreshAfterLogout = postRefreshWithCookie(rawRefreshToken, ApiErrorResponse.class);
        assertThat(refreshAfterLogout.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(refreshAfterLogout.getBody()).isNotNull();
        assertThat(refreshAfterLogout.getBody().code()).isEqualTo("INVALID_REFRESH_TOKEN");
    }

    @Test
    void logoutIsIdempotentWithoutSessionOrWhenRepeated() {
        ResponseEntity<Void> anonymousLogout = restTemplate.postForEntity(
                "/api/v1/auth/logout",
                HttpEntity.EMPTY,
                Void.class);

        assertThat(anonymousLogout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(anonymousLogout.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");

        createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        String rawRefreshToken = extractCookieValue(loginResponse.getHeaders().getFirst(HttpHeaders.SET_COOKIE));

        assertThat(postLogoutWithCookie(rawRefreshToken).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        ResponseEntity<Void> secondLogout = postLogoutWithCookie(rawRefreshToken);
        assertThat(secondLogout.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(secondLogout.getHeaders().getFirst(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
    }

    @Test
    void privateEndpointSendsCacheControlNoStore() {
        createActiveUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        String accessToken = restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("ana@mail.com", "ClaveSegura123"),
                        AccessTokenResponse.class)
                .getBody()
                .accessToken();

        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);

        ResponseEntity<UserMeResponse> meResponse = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(headers),
                UserMeResponse.class);

        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        String cacheControl = meResponse.getHeaders().getCacheControl();
        assertThat(cacheControl).isNotNull().contains("no-store");
    }

    @Test
    void logoutOnlyRevokesCurrentSessionWithoutAffectingOtherDevicesOrOtherUsers() {
        createActiveUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        createActiveUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        String cookieUnoDevice1 = extractCookieValue(restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("uno@mail.com", "ClaveUno123"),
                        AccessTokenResponse.class)
                .getHeaders()
                .getFirst(HttpHeaders.SET_COOKIE));

        String cookieUnoDevice2 = extractCookieValue(restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("uno@mail.com", "ClaveUno123"),
                        AccessTokenResponse.class)
                .getHeaders()
                .getFirst(HttpHeaders.SET_COOKIE));

        String cookieDos = extractCookieValue(restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("dos@mail.com", "ClaveDos123"),
                        AccessTokenResponse.class)
                .getHeaders()
                .getFirst(HttpHeaders.SET_COOKIE));

        assertThat(postLogoutWithCookie(cookieUnoDevice1).getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(postRefreshWithCookie(cookieUnoDevice1, ApiErrorResponse.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<AccessTokenResponse> device2Refresh = postRefreshWithCookie(cookieUnoDevice2, AccessTokenResponse.class);
        assertThat(device2Refresh.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetchMeEmail(device2Refresh.getBody().accessToken())).isEqualTo("uno@mail.com");

        ResponseEntity<AccessTokenResponse> user2Refresh = postRefreshWithCookie(cookieDos, AccessTokenResponse.class);
        assertThat(user2Refresh.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(fetchMeEmail(user2Refresh.getBody().accessToken())).isEqualTo("dos@mail.com");
    }

    private User createActiveUser(String name, String email, String rawPassword) {
        User user = new User(email, passwordEncoder.encode(rawPassword), name, INITIAL_INSTANT);
        user.activate(INITIAL_INSTANT);
        return userRepository.save(user);
    }

    private String fetchMeEmail(String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(accessToken);
        return restTemplate.exchange(
                        "/api/v1/users/me",
                        HttpMethod.GET,
                        new HttpEntity<>(headers),
                        UserMeResponse.class)
                .getBody()
                .email();
    }

    private ResponseEntity<Void> postLogoutWithCookie(String rawCookieValue) {
        HttpHeaders headers = new HttpHeaders();
        headers.add(HttpHeaders.COOKIE, RefreshCookieHelper.COOKIE_NAME + "=" + rawCookieValue);
        return restTemplate.exchange(
                "/api/v1/auth/logout",
                HttpMethod.POST,
                new HttpEntity<>(headers),
                Void.class);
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
        Clock fixedTestClock() {
            return Clock.fixed(INITIAL_INSTANT, ZoneOffset.UTC);
        }
    }
}
