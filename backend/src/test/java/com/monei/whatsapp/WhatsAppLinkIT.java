package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.auth.VerificationTokenGenerator;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.whatsapp.dto.WhatsAppLinkCodeResponse;
import com.monei.whatsapp.dto.WhatsAppLinkStatusResponse;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(OutputCaptureExtension.class)
class WhatsAppLinkIT extends AbstractTwoUserIntegrationTest {

    private static final String TEST_APP_SECRET = "test-whatsapp-app-secret";

    @LocalServerPort
    private int port;

    @Autowired
    private FakeWhatsAppClient fakeWhatsAppClient;

    @Autowired
    private WhatsAppLinkRepository linkRepository;

    @Autowired
    private VerificationTokenGenerator tokenGenerator;

    @Autowired
    private RateLimiter rateLimiter;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
        fakeWhatsAppClient.clear();
        rateLimiter.clear();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
        fakeWhatsAppClient.clear();
        rateLimiter.clear();
    }

    @Test
    void flujoCompletoDeVinculacionYProteccionDeSecretoEnLogsYBd(CapturedOutput output) throws Exception {
        assertThat(restTemplate.getForEntity("/api/v1/whatsapp/link", ApiErrorResponse.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(restTemplate.postForEntity("/api/v1/whatsapp/link-code", null, ApiErrorResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.DELETE,
                HttpEntity.EMPTY,
                ApiErrorResponse.class).getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        TestUserSession userA = createAuthenticatedUser("Ana Link", "wa-link-a@monei.app", "MoneiSegura123!");

        ResponseEntity<WhatsAppLinkStatusResponse> initialStatus = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkStatusResponse.class);
        assertThat(initialStatus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initialStatus.getBody()).isNotNull();
        assertThat(initialStatus.getBody().linked()).isFalse();
        assertThat(initialStatus.getBody().status()).isEqualTo("UNLINKED");
        assertThat(initialStatus.getBody().maskedPhone()).isNull();

        ResponseEntity<WhatsAppLinkCodeResponse> codeResponse = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class);
        assertThat(codeResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(codeResponse.getBody()).isNotNull();
        String code = codeResponse.getBody().code();
        assertThat(code).matches("^\\d{6}$");
        assertThat(codeResponse.getBody().expiresInSeconds()).isEqualTo(600);
        assertThat(codeResponse.getBody().expiresAt()).isNotNull();

        WhatsAppLink persistedPending = linkRepository.findByUserId(userA.userId()).orElseThrow();
        assertThat(persistedPending.getStatus()).isEqualTo(WhatsAppLinkStatus.PENDING);
        assertThat(persistedPending.getCodeHash()).hasSize(64);
        assertThat(persistedPending.getCodeHash()).isEqualTo(tokenGenerator.sha256Hex(code));
        assertThat(persistedPending.getCodeHash()).isNotEqualTo(code);

        ResponseEntity<WhatsAppLinkStatusResponse> pendingStatus = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkStatusResponse.class);
        assertThat(pendingStatus.getBody()).isNotNull();
        assertThat(pendingStatus.getBody().linked()).isFalse();
        assertThat(pendingStatus.getBody().status()).isEqualTo("PENDING");
        assertThat(pendingStatus.getBody().pendingCodeExpiresAt()).isNotNull();

        HttpResponse<String> webhookResponse = sendSignedIncomingText("573001234567", code);
        assertThat(webhookResponse.statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            FakeWhatsAppClient.SentMessage sent = fakeWhatsAppClient.getLastMessage().orElseThrow();
            assertThat(sent.toE164()).isEqualTo("+573001234567");
            assertThat(sent.text()).isEqualTo("Listo, tu número quedó vinculado");
        });

        ResponseEntity<WhatsAppLinkStatusResponse> linkedStatus = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkStatusResponse.class);
        assertThat(linkedStatus.getBody()).isNotNull();
        assertThat(linkedStatus.getBody().linked()).isTrue();
        assertThat(linkedStatus.getBody().status()).isEqualTo("LINKED");
        assertThat(linkedStatus.getBody().maskedPhone()).isEqualTo("+57***4567");
        assertThat(linkedStatus.getBody().linkedAt()).isNotNull();

        ResponseEntity<ApiErrorResponse> conflictResponse = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                ApiErrorResponse.class);
        assertThat(conflictResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflictResponse.getBody()).isNotNull();
        assertThat(conflictResponse.getBody().code()).isEqualTo("WHATSAPP_ALREADY_LINKED");

        String logs = output.getAll();
        assertThat(logs).doesNotContain(code);
        assertThat(logs).doesNotContain("+573001234567");
        assertThat(logs).doesNotContain("573001234567");
    }

    @Test
    void rechazaCodigoRegeneradoExpiradoYReutilizacion() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Carlos Exp", "wa-exp-a@monei.app", "MoneiSegura123!");

        String oldCode = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();

        String regeneratedCode = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();

        assertThat(sendSignedIncomingText("573002223344", oldCode).statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text()).contains("no es válido o expiró");
        });

        jdbcTemplate.update(
                "UPDATE whatsapp_links SET code_expires_at = DATE_SUB(NOW(6), INTERVAL 11 MINUTE) WHERE user_id = ?",
                userA.userId());

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText("573002223344", regeneratedCode).statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text()).contains("no es válido o expiró");
        });
        assertThat(linkRepository.findByUserId(userA.userId()).orElseThrow().getStatus())
                .isEqualTo(WhatsAppLinkStatus.PENDING);

        String validCode = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText("573002223344", validCode).statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("Listo, tu número quedó vinculado");
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText("573007778899", validCode).statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text()).contains("no es válido o expiró");
        });
    }

    @Test
    void pruebaDosUsuariosImpideVincularNumeroDeOtroUsuarioSinRevelarDueno() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "wa-two-a@monei.app", "MoneiSegura123!");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "wa-two-b@monei.app", "MoneiSegura123!");

        String codeA = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();
        assertThat(sendSignedIncomingText("573001112233", codeA).statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(linkRepository.findByUserId(userA.userId()).orElseThrow().getStatus())
                        .isEqualTo(WhatsAppLinkStatus.LINKED));

        WhatsAppLinkStatusResponse statusB = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userB.accessToken())),
                WhatsAppLinkStatusResponse.class).getBody();
        assertThat(statusB).isNotNull();
        assertThat(statusB.linked()).isFalse();
        assertThat(statusB.maskedPhone()).isNull();

        String codeB = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userB.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText("573001112233", codeB).statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).doesNotContain("Usuario Uno");
            assertThat(reply).doesNotContain("wa-two-a@monei.app");
            assertThat(reply).doesNotContain("otra cuenta");
            assertThat(reply).doesNotContain("quedó vinculado");
        });

        assertThat(linkRepository.findByUserId(userA.userId()).orElseThrow().getPhoneE164())
                .isEqualTo("+573001112233");
        assertThat(linkRepository.findByUserId(userB.userId()).orElseThrow().getStatus())
                .isEqualTo(WhatsAppLinkStatus.PENDING);
    }

    @Test
    void desvincularEliminaVinculoYConservaTransaccionesWhatsapp() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Unlink", "wa-del-a@monei.app", "MoneiSegura123!");

        String code = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();
        assertThat(sendSignedIncomingText("573004445566", code).statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(linkRepository.findByUserId(userA.userId()).orElseThrow().getStatus())
                        .isEqualTo(WhatsAppLinkStatus.LINKED));

        jdbcTemplate.update(
                """
                INSERT INTO accounts (user_id, name, type, currency, initial_balance, archived, is_default)
                VALUES (?, 'Efectivo', 'CASH', 'COP', 0.00, FALSE, TRUE)
                """,
                userA.userId());
        jdbcTemplate.update(
                """
                INSERT INTO categories (user_id, name, type, color, icon, is_default)
                VALUES (?, 'Alimentación', 'EXPENSE', '#FF5733', 'utensils', FALSE)
                """,
                userA.userId());

        Long accountId = jdbcTemplate.queryForObject(
                "SELECT id FROM accounts WHERE user_id = ? LIMIT 1",
                Long.class,
                userA.userId());
        Long categoryId = jdbcTemplate.queryForObject(
                "SELECT id FROM categories WHERE user_id = ? AND type = 'EXPENSE' LIMIT 1",
                Long.class,
                userA.userId());
        jdbcTemplate.update(
                """
                INSERT INTO transactions (user_id, account_id, category_id, type, amount, currency, occurred_on, note, source)
                VALUES (?, ?, ?, 'EXPENSE', 15000.00, 'COP', CURRENT_DATE(), 'Almuerzo por WhatsApp', 'WHATSAPP')
                """,
                userA.userId(),
                accountId,
                categoryId);

        ResponseEntity<Void> unlinkResponse = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                Void.class);
        assertThat(unlinkResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        WhatsAppLinkStatusResponse afterUnlink = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkStatusResponse.class).getBody();
        assertThat(afterUnlink).isNotNull();
        assertThat(afterUnlink.linked()).isFalse();
        assertThat(afterUnlink.status()).isEqualTo("UNLINKED");

        Integer preservedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE user_id = ? AND source = 'WHATSAPP'",
                Integer.class,
                userA.userId());
        assertThat(preservedCount).isEqualTo(1);
    }

    @Test
    void aplicaRateLimitDeCincoIntentosPorHoraPorNumero() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Sofia Rate", "wa-rate@monei.app", "MoneiSegura123!");

        String validCode = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();

        for (int i = 0; i < 5; i++) {
            String wrongCode = String.format("99999%d", i);
            if (wrongCode.equals(validCode)) {
                wrongCode = "88888" + i;
            }
            assertThat(sendSignedIncomingText("573009990011", wrongCode).statusCode()).isEqualTo(200);
        }

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(5));

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText("573009990011", validCode).statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text()).contains("demasiados intentos");
        });
        assertThat(linkRepository.findByUserId(userA.userId()).orElseThrow().getStatus())
                .isEqualTo(WhatsAppLinkStatus.PENDING);
    }

    private HttpResponse<String> sendSignedIncomingText(String from, String textBody) throws Exception {
        String messageId = "wamid.link." + UUID.randomUUID();
        String rawBody = """
                {
                  "object": "whatsapp_business_account",
                  "entry": [{
                    "id": "10001",
                    "changes": [{
                      "field": "messages",
                      "value": {
                        "messaging_product": "whatsapp",
                        "messages": [{
                          "from": "%s",
                          "id": "%s",
                          "timestamp": "1797184800",
                          "type": "text",
                          "text": { "body": "%s" }
                        }]
                      }
                    }]
                  }]
                }
                """.formatted(from, messageId, textBody);
        String signature = WhatsAppSignatureVerifier.computeSignature(
                rawBody.getBytes(StandardCharsets.UTF_8),
                TEST_APP_SECRET);
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/webhooks/whatsapp"))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .header("X-Hub-Signature-256", signature)
                .POST(HttpRequest.BodyPublishers.ofString(rawBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }
}
