package com.monei.auth;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.Account;
import com.monei.accounts.AccountRepository;
import com.monei.common.Currency;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.error.ApiException;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Import(SecurityAccessIT.TestProtectedEndpointsConfig.class)
class SecurityAccessIT extends AbstractTwoUserIntegrationTest {

    @Autowired
    private AccountRepository accountRepository;

    @Value("${monei.jwt.secret}")
    private String jwtSecret;

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @Test
    void rejectsUnauthenticatedInvalidAndExpiredTokensWith401Json() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<ApiErrorResponse> noTokenMe = restTemplate.getForEntity("/api/v1/users/me", ApiErrorResponse.class);
        assertThat(noTokenMe.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(noTokenMe.getBody()).isNotNull();
        assertThat(noTokenMe.getBody().code()).isEqualTo("UNAUTHORIZED");

        ResponseEntity<ApiErrorResponse> invalidTokenMe = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders("token.invalido.firma")),
                ApiErrorResponse.class);
        assertThat(invalidTokenMe.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(invalidTokenMe.getBody()).isNotNull();
        assertThat(invalidTokenMe.getBody().code()).isEqualTo("UNAUTHORIZED");

        JwtService pastJwtService = new JwtService(
                jwtSecret,
                15,
                Clock.fixed(Instant.now().minus(Duration.ofMinutes(20)), ZoneOffset.UTC));
        String expiredToken = pastJwtService.generateAccessToken(userA.userId(), userA.email());

        ResponseEntity<ApiErrorResponse> expiredTokenMe = restTemplate.exchange(
                "/api/v1/users/me",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(expiredToken)),
                ApiErrorResponse.class);
        assertThat(expiredTokenMe.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(expiredTokenMe.getBody()).isNotNull();
        assertThat(expiredTokenMe.getBody().code()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void newEndpointWithoutSecurityConfigIsProtectedByDefault() {
        ResponseEntity<ApiErrorResponse> anonymousPing = restTemplate.getForEntity(
                "/api/v1/test-protected/ping",
                ApiErrorResponse.class);
        assertThat(anonymousPing.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<Map> authenticatedPing = restTemplate.exchange(
                "/api/v1/test-protected/ping?userId=999999",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                Map.class);
        assertThat(authenticatedPing.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(authenticatedPing.getBody()).isNotNull();
        assertThat(((Number) authenticatedPing.getBody().get("userId")).longValue()).isEqualTo(userA.userId());
    }

    @Test
    void twoUsersCannotReadOrModifyEachOthersResourcesAndReceive404() {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        Account accountA = accountRepository.save(
                new Account(userA.userId(), "Billetera de Uno", Currency.COP, new BigDecimal("50000.00")));

        // Usuario A sí accede y puede actualizar su propio recurso.
        ResponseEntity<Map> readOwn = restTemplate.exchange(
                "/api/v1/test-protected/accounts/" + accountA.getId(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                Map.class);
        assertThat(readOwn.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readOwn.getBody().get("name")).isEqualTo("Billetera de Uno");

        // Usuario B intenta leer el recurso de A -> recibe 404 idéntico a un ID inexistente.
        ResponseEntity<ApiErrorResponse> readForeign = restTemplate.exchange(
                "/api/v1/test-protected/accounts/" + accountA.getId(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);
        ResponseEntity<ApiErrorResponse> readMissing = restTemplate.exchange(
                "/api/v1/test-protected/accounts/999999",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);

        assertThat(readForeign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(readMissing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(readForeign.getBody()).isNotNull();
        assertThat(readMissing.getBody()).isNotNull();
        assertThat(readForeign.getBody().code()).isEqualTo(readMissing.getBody().code()).isEqualTo("NOT_FOUND");
        assertThat(readForeign.getBody().message()).isEqualTo(readMissing.getBody().message());

        // Usuario B intenta modificar el recurso de A -> recibe 404 y el dato en BD queda intacto.
        ResponseEntity<ApiErrorResponse> updateForeign = restTemplate.exchange(
                "/api/v1/test-protected/accounts/" + accountA.getId(),
                HttpMethod.PUT,
                new HttpEntity<>(new RenameAccountRequest("Secuestrada"), bearerHeaders(userB)),
                ApiErrorResponse.class);
        assertThat(updateForeign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(updateForeign.getBody().code()).isEqualTo("NOT_FOUND");

        Account unchanged = accountRepository.findById(accountA.getId()).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Billetera de Uno");
    }

    record RenameAccountRequest(String name) {
    }

    @TestConfiguration
    static class TestProtectedEndpointsConfig {

        @Bean
        TestProtectedController testProtectedController(
                CurrentUserProvider currentUserProvider,
                AccountRepository accountRepository) {
            return new TestProtectedController(currentUserProvider, accountRepository);
        }
    }

    /**
     * Controlador exclusivo de pruebas para validar protección por defecto y filtrado por propietario.
     */
    @RestController
    @RequestMapping("/api/v1/test-protected")
    static class TestProtectedController {

        private final CurrentUserProvider currentUserProvider;
        private final AccountRepository accountRepository;

        TestProtectedController(
                CurrentUserProvider currentUserProvider,
                AccountRepository accountRepository) {
            this.currentUserProvider = currentUserProvider;
            this.accountRepository = accountRepository;
        }

        @GetMapping("/ping")
        ResponseEntity<Map<String, Object>> ping() {
            return ResponseEntity.ok(Map.of("userId", currentUserProvider.requireUserId()));
        }

        @GetMapping("/accounts/{id}")
        ResponseEntity<Map<String, Object>> getAccount(@PathVariable Long id) {
            Long userId = currentUserProvider.requireUserId();
            Account account = accountRepository.findByIdAndUserId(id, userId)
                    .orElseThrow(() -> ApiException.notFound("Recurso no encontrado."));
            return ResponseEntity.ok(Map.of("id", account.getId(), "name", account.getName()));
        }

        @PutMapping("/accounts/{id}")
        ResponseEntity<Map<String, Object>> renameAccount(
                @PathVariable Long id,
                @RequestBody RenameAccountRequest request) {
            Long userId = currentUserProvider.requireUserId();
            Account account = accountRepository.findByIdAndUserId(id, userId)
                    .orElseThrow(() -> ApiException.notFound("Recurso no encontrado."));
            account.rename(request.name());
            Account saved = accountRepository.save(account);
            return ResponseEntity.ok(Map.of("id", saved.getId(), "name", saved.getName()));
        }
    }
}
