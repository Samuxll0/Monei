package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.auth.UserVerifiedEvent;
import com.monei.categories.CategorySeeder;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.whatsapp.dto.WhatsAppLinkCodeResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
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
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@ExtendWith(OutputCaptureExtension.class)
class WhatsAppUnlinkedIT extends AbstractTwoUserIntegrationTest {

    private static final String TEST_APP_SECRET = "test-whatsapp-app-secret";

    @LocalServerPort
    private int port;

    @Autowired
    private FakeWhatsAppClient fakeWhatsAppClient;

    @Autowired
    private WhatsAppLinkRepository linkRepository;

    @Autowired
    private WhatsAppMessageRepository messageRepository;

    @Autowired
    private CategorySeeder categorySeeder;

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
    void numeroDesconocidoSoloRecibeInstruccionesHastaTresVecesPorHoraYSinGuardarDatos(
            CapturedOutput output) throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Protegida", "wa-unlinked-a@monei.app", "MoneiSegura123!");
        createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userA.userId(), userA.email()));

        String unknownPhone = "573009998877";
        String m1 = "wamid.unk.1." + UUID.randomUUID();
        String m2 = "wamid.unk.2." + UUID.randomUUID();
        String m3 = "wamid.unk.3." + UUID.randomUUID();
        String m4 = "wamid.unk.4." + UUID.randomUUID();

        assertThat(sendSignedIncomingText(m1, unknownPhone, "gasté 20000 en almuerzo").statusCode()).isEqualTo(200);
        assertThat(sendSignedIncomingText(m2, unknownPhone, "saldo").statusCode()).isEqualTo(200);
        assertThat(sendSignedIncomingText(m3, unknownPhone, "borrar último").statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(3));

        assertThat(fakeWhatsAppClient.getSentMessages())
                .extracting(FakeWhatsAppClient.SentMessage::text)
                .containsOnly(WhatsAppMessageHandler.REPLY_UNLINKED_INSTRUCTIONS);

        assertThat(sendSignedIncomingText(m4, unknownPhone, "resumen").statusCode()).isEqualTo(200);
        Thread.sleep(300L);
        assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(3);

        for (String id : java.util.List.of(m1, m2, m3, m4)) {
            WhatsAppMessage msg = messageRepository.findByMessageId(id).orElseThrow();
            assertThat(msg.getUserId()).isNull();
            assertThat(msg.getTransactionId()).isNull();
        }

        assertThat(getTransactions(userA.accessToken()).totalElements()).isZero();
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("100000.00");

        String logs = output.getAll();
        assertThat(logs).doesNotContain("gasté 20000 en almuerzo");
        assertThat(logs).doesNotContain("+573009998877");
        assertThat(logs).doesNotContain("573009998877");
    }

    @Test
    void numeroDesvinculadoDejaDeFuncionarDeInmediatoYRevinculadoNoHeredaAcceso() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Uno", "wa-unlink-a@monei.app", "MoneiSegura123!");
        TestUserSession userB = createAuthenticatedUser("Luis Dos", "wa-unlink-b@monei.app", "MoneiSegura123!");

        createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        createAccount(userB.accessToken(), "Nequi", "DIGITAL_WALLET", "500000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userA.userId(), userA.email()));
        categorySeeder.onUserVerified(new UserVerifiedEvent(userB.userId(), userB.email()));

        String sharedPhone = "573001112233";
        linkUserPhone(userA, sharedPhone);

        assertThat(sendSignedIncomingText(
                "wamid.a.tx." + UUID.randomUUID(),
                sharedPhone,
                "gasté 20000 en almuerzo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("80000.00");

        ResponseEntity<Void> unlinkResponse = restTemplate.exchange(
                "/api/v1/whatsapp/link",
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                Void.class);
        assertThat(unlinkResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.after.unlink.1." + UUID.randomUUID(),
                sharedPhone,
                "gasté 10000 en café").statusCode()).isEqualTo(200);
        assertThat(sendSignedIncomingText(
                "wamid.after.unlink.2." + UUID.randomUUID(),
                sharedPhone,
                "saldo").statusCode()).isEqualTo(200);
        assertThat(sendSignedIncomingText(
                "wamid.after.unlink.3." + UUID.randomUUID(),
                sharedPhone,
                "borrar último").statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(3));
        assertThat(fakeWhatsAppClient.getSentMessages())
                .extracting(FakeWhatsAppClient.SentMessage::text)
                .containsOnly(WhatsAppMessageHandler.REPLY_UNLINKED_INSTRUCTIONS);

        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("80000.00");
        assertThat(getTransactions(userA.accessToken()).totalElements()).isEqualTo(1);

        linkUserPhone(userB, sharedPhone);

        assertThat(sendSignedIncomingText(
                "wamid.b.saldo." + UUID.randomUUID(),
                sharedPhone,
                "saldo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).contains("Nequi: $500.000");
            assertThat(reply).doesNotContain("Efectivo");
            assertThat(reply).doesNotContain("80.000");
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.b.undo." + UUID.randomUUID(),
                sharedPhone,
                "borrar último").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("No tienes movimientos recientes por WhatsApp para borrar.");
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.b.tx." + UUID.randomUUID(),
                sharedPhone,
                "gasté 50000 en almuerzo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        assertThat(getBalance(userB.accessToken())).isEqualByComparingTo("450000.00");
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("80000.00");
        assertThat(getTransactions(userA.accessToken()).totalElements()).isEqualTo(1);
    }

    private void linkUserPhone(TestUserSession user, String rawPhone) throws Exception {
        String code = restTemplate.exchange(
                "/api/v1/whatsapp/link-code",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(user.accessToken())),
                WhatsAppLinkCodeResponse.class).getBody().code();
        assertThat(sendSignedIncomingText("wamid.link." + UUID.randomUUID(), rawPhone, code).statusCode())
                .isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(linkRepository.findByUserId(user.userId()).orElseThrow().getStatus())
                        .isEqualTo(WhatsAppLinkStatus.LINKED));
        fakeWhatsAppClient.clear();
    }

    private void createAccount(String token, String name, String type, String initialBalance) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<AccountResponse> response = restTemplate.exchange(
                "/api/v1/accounts",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("name", name, "type", type, "initialBalance", new BigDecimal(initialBalance)),
                        headers),
                AccountResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
    }

    private PagedTransactionsResponse getTransactions(String token) {
        ResponseEntity<PagedTransactionsResponse> response = restTemplate.exchange(
                "/api/v1/transactions?page=0&size=20",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                PagedTransactionsResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private BigDecimal getBalance(String token) {
        ResponseEntity<AccountsListResponse> response = restTemplate.exchange(
                "/api/v1/accounts",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                AccountsListResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().accounts().getFirst().balance();
    }

    private HttpResponse<String> sendSignedIncomingText(String messageId, String from, String textBody)
            throws Exception {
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
