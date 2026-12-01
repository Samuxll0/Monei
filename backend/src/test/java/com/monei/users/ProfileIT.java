package com.monei.users;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.auth.RefreshCookieHelper;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.LoginRequest;
import com.monei.auth.dto.MessageResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.users.dto.ChangePasswordRequest;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ProfileIT extends AbstractTwoUserIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private RateLimiter rateLimiter;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
        rateLimiter.clear();
    }

    @Test
    void updatesNameAndReflectsImmediatelyInUsersMeWithoutChangingEmail() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpRequest patchRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/users/me"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userA.accessToken())
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(
                        "{\"name\":\"  Ana María Gómez  \",\"email\":\"hack@otro.com\"}"))
                .build();

        HttpResponse<String> patchResponse = httpClient.send(patchRequest, HttpResponse.BodyHandlers.ofString());

        assertThat(patchResponse.statusCode()).isEqualTo(200);
        assertThat(patchResponse.body()).contains("\"name\":\"Ana María Gómez\"");
        assertThat(patchResponse.body()).contains("\"email\":\"ana@mail.com\"");
        assertThat(patchResponse.body()).doesNotContain("passwordHash");
        assertThat(patchResponse.body()).doesNotContain("hack@otro.com");

        ResponseEntity<UserMeResponse> meResponse = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                UserMeResponse.class);

        assertThat(meResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meResponse.getBody()).isNotNull();
        assertThat(meResponse.getBody().name()).isEqualTo("Ana María Gómez");
        assertThat(meResponse.getBody().email()).isEqualTo("ana@mail.com");
    }

    @Test
    void changesPasswordAndRevokesOtherSessionsKeepingCurrentSessionAlive() {
        createActiveOnly("Ana Gómez", "ana@mail.com", "ClaveActual123");

        LoginTokens device1 = loginWithCookie("ana@mail.com", "ClaveActual123");
        LoginTokens device2 = loginWithCookie("ana@mail.com", "ClaveActual123");

        ResponseEntity<MessageResponse> changeResponse = restTemplate.exchange(
                "/api/v1/users/me/password",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ChangePasswordRequest("ClaveActual123", "ClaveNuevaSegura456"),
                        bearerHeaders(device1.accessToken())),
                MessageResponse.class);

        assertThat(changeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(changeResponse.getBody()).isNotNull();

        // La clave anterior ya no sirve; la nueva sí.
        ResponseEntity<ApiErrorResponse> oldLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveActual123"),
                ApiErrorResponse.class);
        assertThat(oldLogin.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<AccessTokenResponse> newLogin = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveNuevaSegura456"),
                AccessTokenResponse.class);
        assertThat(newLogin.getStatusCode()).isEqualTo(HttpStatus.OK);

        // El otro dispositivo queda revocado, mientras la sesión actual sigue vigente.
        assertThat(postRefreshWithCookie(device2.refreshCookie()).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<AccessTokenResponse> currentDeviceRefresh = postRefreshWithCookie(device1.refreshCookie());
        assertThat(currentDeviceRefresh.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(currentDeviceRefresh.getBody()).isNotNull();
        assertThat(currentDeviceRefresh.getBody().accessToken()).isNotBlank();
    }

    @Test
    void rejectsWrongCurrentPasswordWithoutChangingPasswordAndEnforcesRateLimit() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveActual123");

        for (int attempt = 1; attempt <= 5; attempt++) {
            ResponseEntity<ApiErrorResponse> invalidAttempt = restTemplate.exchange(
                    "/api/v1/users/me/password",
                    HttpMethod.POST,
                    new HttpEntity<>(
                            new ChangePasswordRequest("ClaveIncorrecta", "ClaveNuevaSegura456"),
                            bearerHeaders(userA)),
                    ApiErrorResponse.class);

            assertThat(invalidAttempt.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(invalidAttempt.getBody()).isNotNull();
            assertThat(invalidAttempt.getBody().code()).isEqualTo("CURRENT_PASSWORD_INVALID");
        }

        // El 6º intento dentro de 15 min devuelve 429 TOO_MANY_REQUESTS.
        ResponseEntity<ApiErrorResponse> rateLimited = restTemplate.exchange(
                "/api/v1/users/me/password",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ChangePasswordRequest("ClaveIncorrecta", "ClaveNuevaSegura456"),
                        bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(rateLimited.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(rateLimited.getBody()).isNotNull();
        assertThat(rateLimited.getBody().code()).isEqualTo("TOO_MANY_REQUESTS");

        // La contraseña original sigue intacta.
        assertThat(restTemplate.postForEntity(
                        "/api/v1/auth/login",
                        new LoginRequest("ana@mail.com", "ClaveActual123"),
                        AccessTokenResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    @Test
    void rejectsNewPasswordSameAsCurrentOrInvalid() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveActual123");

        ResponseEntity<ApiErrorResponse> samePassword = restTemplate.exchange(
                "/api/v1/users/me/password",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ChangePasswordRequest("ClaveActual123", "ClaveActual123"),
                        bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(samePassword.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(samePassword.getBody()).isNotNull();
        assertThat(samePassword.getBody().code()).isEqualTo("PASSWORD_SAME_AS_CURRENT");

        ResponseEntity<ApiErrorResponse> shortPassword = restTemplate.exchange(
                "/api/v1/users/me/password",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ChangePasswordRequest("ClaveActual123", "corta"),
                        bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(shortPassword.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(shortPassword.getBody()).isNotNull();
        assertThat(shortPassword.getBody().code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void twoUsersIsolationEditingProfileOrPasswordForUserADoesNotAffectUserB() throws IOException, InterruptedException {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        createActiveOnly("Usuario Dos", "dos@mail.com", "ClaveDos123");
        LoginTokens sessionB = loginWithCookie("dos@mail.com", "ClaveDos123");

        HttpRequest patchRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/users/me"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userA.accessToken())
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"name\":\"Uno Editado\"}"))
                .build();
        assertThat(httpClient.send(patchRequest, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);

        ResponseEntity<MessageResponse> changePasswordA = restTemplate.exchange(
                "/api/v1/users/me/password",
                HttpMethod.POST,
                new HttpEntity<>(
                        new ChangePasswordRequest("ClaveUno123", "ClaveUnoNueva456"),
                        bearerHeaders(userA)),
                MessageResponse.class);
        assertThat(changePasswordA.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Usuario B mantiene nombre, contraseña y sesión intactos.
        ResponseEntity<AccessTokenResponse> refreshB = postRefreshWithCookie(sessionB.refreshCookie());
        assertThat(refreshB.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<UserMeResponse> meB = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(refreshB.getBody().accessToken())),
                UserMeResponse.class);
        assertThat(meB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(meB.getBody()).isNotNull();
        assertThat(meB.getBody().name()).isEqualTo("Usuario Dos");
        assertThat(meB.getBody().email()).isEqualTo("dos@mail.com");
    }

    private void createActiveOnly(String name, String email, String rawPassword) {
        Instant now = Instant.now();
        User user = new User(email, passwordEncoder.encode(rawPassword), name, now);
        user.activate(now);
        userRepository.save(user);
    }

    private record LoginTokens(String accessToken, String refreshCookie) {
    }

    private LoginTokens loginWithCookie(String email, String password) {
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
        String rawCookie = end >= 0 ? setCookie.substring(start, end) : setCookie.substring(start);
        return new LoginTokens(response.getBody().accessToken(), rawCookie);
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
}
