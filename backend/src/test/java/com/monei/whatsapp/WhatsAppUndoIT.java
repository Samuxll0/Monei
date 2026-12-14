package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.auth.UserVerifiedEvent;
import com.monei.categories.CategoryRepository;
import com.monei.categories.CategorySeeder;
import com.monei.categories.CategoryType;
import com.monei.nlp.DateDetector;
import com.monei.transactions.TransactionSource;
import com.monei.transactions.TransactionType;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import com.monei.whatsapp.dto.WhatsAppLinkCodeResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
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
class WhatsAppUndoIT extends AbstractTwoUserIntegrationTest {

    private static final String TEST_APP_SECRET = "test-whatsapp-app-secret";

    @LocalServerPort
    private int port;

    @Autowired
    private FakeWhatsAppClient fakeWhatsAppClient;

    @Autowired
    private WhatsAppLinkRepository linkRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private CategorySeeder categorySeeder;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
        fakeWhatsAppClient.clear();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
        fakeWhatsAppClient.clear();
    }

    @Test
    void deshaceDosMovimientosDeWhatsappEnOrdenInvirtiendoSaldoYConservaMovimientosDeApp(
            CapturedOutput output) throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Undo", "wa-undo-a@monei.app", "MoneiSegura123!");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userA.userId(), userA.email()));
        Long transportCatId = categoryRepository.findAllByUserIdAndTypeOrdered(userA.userId(), CategoryType.EXPENSE)
                .stream()
                .filter(c -> "Transporte".equals(c.getName()))
                .findFirst()
                .orElseThrow()
                .getId();
        linkUserPhone(userA, "573001234567");

        assertThat(sendSignedIncomingText(
                "wamid.undo.wa1." + UUID.randomUUID(),
                "573001234567",
                "gasté 10000 en café").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        createAppExpense(userA.accessToken(), cashId, transportCatId, new BigDecimal("15000.00"), "Taxi app");

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.undo.wa2." + UUID.randomUUID(),
                "573001234567",
                "gasté 20000 en almuerzo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("55000.00");

        String todayFormatted = LocalDate.now(DateDetector.APP_ZONE)
                .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.undo.cmd1." + UUID.randomUUID(),
                "573001234567",
                "borrar último").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("🗑️ Borré: Gasto $20.000 · Comida · " + todayFormatted + ".");
        });
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("75000.00");
        assertThat(getTransactions(userA.accessToken()).content()).hasSize(2);

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.undo.cmd2." + UUID.randomUUID(),
                "573001234567",
                "deshacer").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("🗑️ Borré: Gasto $10.000 · Comida · " + todayFormatted + ".");
        });
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("85000.00");
        List<TransactionResponse> remaining = getTransactions(userA.accessToken()).content();
        assertThat(remaining).hasSize(1);
        assertThat(remaining.getFirst().source()).isEqualTo(TransactionSource.APP);
        assertThat(remaining.getFirst().amount()).isEqualByComparingTo("15000.00");

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.undo.cmd3." + UUID.randomUUID(),
                "573001234567",
                "eliminar último").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("No tienes movimientos recientes por WhatsApp para borrar.");
        });
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("85000.00");
        assertThat(getTransactions(userA.accessToken()).content()).hasSize(1);

        String logs = output.getAll();
        assertThat(logs).doesNotContain("20000");
        assertThat(logs).doesNotContain("10000");
        assertThat(logs).doesNotContain("+573001234567");
        assertThat(logs).doesNotContain("573001234567");
    }

    @Test
    void noBorraMovimientosWhatsappMayoresA24HorasNiRecurrentes() throws Exception {
        TestUserSession user = createAuthenticatedUser("Diego Viejo", "wa-undo-old@monei.app", "MoneiSegura123!");
        Long cashId = createAccount(user.accessToken(), "Efectivo", "CASH", "100000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(user.userId(), user.email()));
        Long foodCatId = categoryRepository.findAllByUserIdAndTypeOrdered(user.userId(), CategoryType.EXPENSE)
                .stream()
                .filter(c -> "Comida".equals(c.getName()))
                .findFirst()
                .orElseThrow()
                .getId();
        linkUserPhone(user, "573002223344");

        assertThat(sendSignedIncomingText(
                "wamid.undo.old." + UUID.randomUUID(),
                "573002223344",
                "gasté 20000 en almuerzo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        jdbcTemplate.update(
                "UPDATE transactions SET created_at = DATE_SUB(NOW(6), INTERVAL 25 HOUR) WHERE user_id = ?",
                user.userId());
        jdbcTemplate.update(
                """
                INSERT INTO transactions (user_id, account_id, category_id, type, amount, currency, occurred_on, note, source)
                VALUES (?, ?, ?, 'EXPENSE', 30000.00, 'COP', CURRENT_DATE(), 'Recurrente mensual', 'RECURRING')
                """,
                user.userId(),
                cashId,
                foodCatId);

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.undo.cmd.old." + UUID.randomUUID(),
                "573002223344",
                "borrar ultimo").statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("No tienes movimientos recientes por WhatsApp para borrar.");
        });
        assertThat(getTransactions(user.accessToken()).content()).hasSize(2);
        assertThat(getBalance(user.accessToken())).isEqualByComparingTo("50000.00");
    }

    @Test
    void comandoDuplicadoConMismoMessageIdNoBorraSegundoMovimiento() throws Exception {
        TestUserSession user = createAuthenticatedUser("Lucia Dup", "wa-undo-dup@monei.app", "MoneiSegura123!");
        createAccount(user.accessToken(), "Efectivo", "CASH", "100000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(user.userId(), user.email()));
        linkUserPhone(user, "573005556677");

        assertThat(sendSignedIncomingText(
                "wamid.undo.d1." + UUID.randomUUID(),
                "573005556677",
                "gasté 10000 en café").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        assertThat(sendSignedIncomingText(
                "wamid.undo.d2." + UUID.randomUUID(),
                "573005556677",
                "gasté 20000 en almuerzo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(2));

        fakeWhatsAppClient.clear();
        String undoMessageId = "wamid.undo.idem." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(undoMessageId, "573005556677", "borrar último").statusCode())
                .isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        assertThat(sendSignedIncomingText(undoMessageId, "573005556677", "borrar último").statusCode())
                .isEqualTo(200);
        Thread.sleep(300L);

        assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
        List<TransactionResponse> remaining = getTransactions(user.accessToken()).content();
        assertThat(remaining).hasSize(1);
        assertThat(remaining.getFirst().amount()).isEqualByComparingTo("10000.00");
        assertThat(getBalance(user.accessToken())).isEqualByComparingTo("90000.00");
    }

    @Test
    void pruebaDosUsuariosImpideDeshacerMovimientosDeOtroUsuario() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana A", "wa-undo-two-a@monei.app", "MoneiSegura123!");
        TestUserSession userB = createAuthenticatedUser("Luis B", "wa-undo-two-b@monei.app", "MoneiSegura123!");

        createAccount(userA.accessToken(), "Efectivo", "CASH", "200000.00");
        createAccount(userB.accessToken(), "Nequi", "CASH", "300000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userA.userId(), userA.email()));
        categorySeeder.onUserVerified(new UserVerifiedEvent(userB.userId(), userB.email()));
        linkUserPhone(userA, "573001112233");
        linkUserPhone(userB, "573004445566");

        assertThat(sendSignedIncomingText(
                "wamid.undo.twoa." + UUID.randomUUID(),
                "573001112233",
                "gasté 25000 en almuerzo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.undo.twob." + UUID.randomUUID(),
                "573004445566",
                "borrar último").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("No tienes movimientos recientes por WhatsApp para borrar.");
        });

        assertThat(getTransactions(userA.accessToken()).content()).hasSize(1);
        assertThat(getBalance(userA.accessToken())).isEqualByComparingTo("175000.00");
        assertThat(getBalance(userB.accessToken())).isEqualByComparingTo("300000.00");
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

    private Long createAccount(String token, String name, String type, String initialBalance) {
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
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }

    private void createAppExpense(
            String token,
            Long accountId,
            Long categoryId,
            BigDecimal amount,
            String note) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<TransactionResponse> response = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "type", "EXPENSE",
                                "amount", amount,
                                "accountId", accountId,
                                "categoryId", categoryId,
                                "occurredOn", LocalDate.now(DateDetector.APP_ZONE).toString(),
                                "note", note),
                        headers),
                TransactionResponse.class);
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
