package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.auth.UserVerifiedEvent;
import com.monei.categories.CategorySeeder;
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
class WhatsAppMessageTransactionIT extends AbstractTwoUserIntegrationTest {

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
    void registraGastoDesdeWebhookActualizaSaldoRegistraTrazabilidadYSinSecretosEnLogs(CapturedOutput output)
            throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Mensajes", "wa-tx-a@monei.app", "MoneiSegura123!");
        setupDefaultData(userA, "Efectivo", "100000.00");
        linkUserPhone(userA, "573001234567");

        String messageId = "wamid.tx.expense." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(messageId, "573001234567", "gasté 20000 en almuerzo con efectivo")
                .statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            String todayFormatted = LocalDate.now(DateDetector.APP_ZONE)
                    .format(DateTimeFormatter.ofPattern("dd/MM/yyyy"));
            assertThat(reply).contains("✅ Gasto guardado: $20.000 · Comida · Efectivo · " + todayFormatted
                    + ". Saldo de Efectivo: $80.000.");
            assertThat(reply).contains("Usé la fecha de hoy.");
            assertThat(reply).contains("Escribe \"borrar último\" si fue un error.");
        });

        PagedTransactionsResponse txs = getTransactions(userA.accessToken());
        assertThat(txs.content()).hasSize(1);
        TransactionResponse tx = txs.content().getFirst();
        assertThat(tx.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(tx.amount()).isEqualByComparingTo("20000.00");
        assertThat(tx.categoryName()).isEqualTo("Comida");
        assertThat(tx.accountName()).isEqualTo("Efectivo");
        assertThat(tx.occurredOn()).isEqualTo(LocalDate.now(DateDetector.APP_ZONE));
        assertThat(tx.source()).isEqualTo(TransactionSource.WHATSAPP);

        AccountsListResponse accounts = getAccounts(userA.accessToken());
        assertThat(accounts.accounts()).hasSize(1);
        assertThat(accounts.accounts().getFirst().balance()).isEqualByComparingTo("80000.00");

        WhatsAppMessage loggedMsg = messageRepository.findByMessageId(messageId).orElseThrow();
        assertThat(loggedMsg.getUserId()).isEqualTo(userA.userId());
        assertThat(loggedMsg.getTransactionId()).isEqualTo(tx.id());

        String logs = output.getAll();
        assertThat(logs).doesNotContain("gasté 20000 en almuerzo con efectivo");
        assertThat(logs).doesNotContain("+573001234567");
        assertThat(logs).doesNotContain("573001234567");
    }

    @Test
    void registraIngresoYCategoriaDesconocidaCaeEnOtros() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Carlos Ingreso", "wa-tx-inc@monei.app", "MoneiSegura123!");
        setupDefaultData(userA, "Efectivo", "50000.00");
        linkUserPhone(userA, "573002223344");

        String incomeMsgId = "wamid.tx.inc." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(incomeMsgId, "573002223344", "recibí 500000 de salario").statusCode())
                .isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).contains("✅ Ingreso guardado: $500.000 · Salario · Efectivo · ");
            assertThat(reply).contains("Saldo de Efectivo: $550.000.");
            assertThat(reply).contains("Escribe \"borrar último\" si fue un error.");
        });

        fakeWhatsAppClient.clear();
        String unknownCatMsgId = "wamid.tx.oth." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(unknownCatMsgId, "573002223344", "gasté 12000 en compra rara xyz")
                .statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).contains("✅ Gasto guardado: $12.000 · Otros · Efectivo · ");
            assertThat(reply).contains("Saldo de Efectivo: $538.000.");
            assertThat(reply).contains("No reconocí la categoría, usé Otros");
            assertThat(reply).contains("Escribe \"borrar último\" si fue un error.");
        });

        PagedTransactionsResponse txs = getTransactions(userA.accessToken());
        assertThat(txs.content()).hasSize(2);

        TransactionResponse fallbackExpense = txs.content().stream()
                .filter(t -> t.type() == TransactionType.EXPENSE)
                .findFirst()
                .orElseThrow();
        assertThat(fallbackExpense.amount()).isEqualByComparingTo("12000.00");
        assertThat(fallbackExpense.categoryName()).isEqualTo("Otros");
        assertThat(fallbackExpense.source()).isEqualTo(TransactionSource.WHATSAPP);

        TransactionResponse income = txs.content().stream()
                .filter(t -> t.type() == TransactionType.INCOME)
                .findFirst()
                .orElseThrow();
        assertThat(income.amount()).isEqualByComparingTo("500000.00");
        assertThat(income.categoryName()).isEqualTo("Salario");
        assertThat(income.source()).isEqualTo(TransactionSource.WHATSAPP);

        AccountsListResponse accounts = getAccounts(userA.accessToken());
        assertThat(accounts.accounts().getFirst().balance()).isEqualByComparingTo("538000.00");
    }

    @Test
    void rechazaSinMontoYEvitaDuplicadosConMismoMessageIdYSinCuentasActivas() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Laura Valid", "wa-tx-dup@monei.app", "MoneiSegura123!");
        setupDefaultData(userA, "Efectivo", "100000.00");
        linkUserPhone(userA, "573005556677");

        String missingAmountMsgId = "wamid.tx.nomount." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(missingAmountMsgId, "573005556677", "almuerzo en el centro").statusCode())
                .isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).contains("No encontré un monto");
            assertThat(reply.toLowerCase()).doesNotContain("guardado");
        });

        assertThat(getTransactions(userA.accessToken()).content()).isEmpty();
        WhatsAppMessage notSavedMsg = messageRepository.findByMessageId(missingAmountMsgId).orElseThrow();
        assertThat(notSavedMsg.getTransactionId()).isNull();

        fakeWhatsAppClient.clear();
        String duplicateMsgId = "wamid.tx.dup." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(duplicateMsgId, "573005556677", "gasté 15000 en almuerzo").statusCode())
                .isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1));

        assertThat(sendSignedIncomingText(duplicateMsgId, "573005556677", "gasté 15000 en almuerzo").statusCode())
                .isEqualTo(200);
        Thread.sleep(300L);
        assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
        assertThat(getTransactions(userA.accessToken()).content()).hasSize(1);
        assertThat(getAccounts(userA.accessToken()).accounts().getFirst().balance())
                .isEqualByComparingTo("85000.00");

        TestUserSession userNoAccounts = createAuthenticatedUser(
                "Pedro SinCuenta", "wa-tx-noacc@monei.app", "MoneiSegura123!");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userNoAccounts.userId(), userNoAccounts.email()));
        linkUserPhone(userNoAccounts, "573008889900");

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.tx.noacc." + UUID.randomUUID(),
                "573008889900",
                "gasté 10000 en almuerzo").statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text().toLowerCase())
                    .doesNotContain("guardado");
        });
        assertThat(getTransactions(userNoAccounts.accessToken()).content()).isEmpty();
    }

    @Test
    void pruebaDosUsuariosAislaCompletamenteSaldosYMovimientos() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Dos", "wa-two-tx-a@monei.app", "MoneiSegura123!");
        TestUserSession userB = createAuthenticatedUser("Luis Dos", "wa-two-tx-b@monei.app", "MoneiSegura123!");

        setupDefaultData(userA, "Efectivo", "200000.00");
        setupDefaultData(userB, "Nequi", "300000.00");
        linkUserPhone(userA, "573001112233");
        linkUserPhone(userB, "573004445566");

        assertThat(sendSignedIncomingText(
                "wamid.two.a." + UUID.randomUUID(),
                "573001112233",
                "gasté 25000 en almuerzo").statusCode()).isEqualTo(200);
        assertThat(sendSignedIncomingText(
                "wamid.two.b." + UUID.randomUUID(),
                "573004445566",
                "gasté 40000 en almuerzo con nequi").statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(2));

        PagedTransactionsResponse txsA = getTransactions(userA.accessToken());
        PagedTransactionsResponse txsB = getTransactions(userB.accessToken());
        assertThat(txsA.content()).hasSize(1);
        assertThat(txsA.content().getFirst().amount()).isEqualByComparingTo("25000.00");
        assertThat(txsA.content().getFirst().accountName()).isEqualTo("Efectivo");

        assertThat(txsB.content()).hasSize(1);
        assertThat(txsB.content().getFirst().amount()).isEqualByComparingTo("40000.00");
        assertThat(txsB.content().getFirst().accountName()).isEqualTo("Nequi");

        assertThat(getAccounts(userA.accessToken()).accounts().getFirst().balance())
                .isEqualByComparingTo("175000.00");
        assertThat(getAccounts(userB.accessToken()).accounts().getFirst().balance())
                .isEqualByComparingTo("260000.00");
    }

    @Test
    void respetaConfiguracionDeMonedaYFechaDelUsuarioEnConfirmacion() throws Exception {
        TestUserSession user = createAuthenticatedUser("Sofia Config", "wa-tx-cfg@monei.app", "MoneiSegura123!");
        updateSettings(user.accessToken(), Map.of("mainCurrency", "USD", "dateFormat", "YYYY-MM-DD"));
        setupDefaultData(user, "Efectivo", "100.00");
        linkUserPhone(user, "573007771122");

        String messageId = "wamid.tx.cfg." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(messageId, "573007771122", "gasté 20 en almuerzo").statusCode())
                .isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            String todayIso = LocalDate.now(DateDetector.APP_ZONE).format(DateTimeFormatter.ISO_LOCAL_DATE);
            assertThat(reply).contains("✅ Gasto guardado: US$20.00 · Comida · Efectivo · " + todayIso
                    + ". Saldo de Efectivo: US$80.00.");
            assertThat(reply).contains("Usé tu cuenta predeterminada · Usé la fecha de hoy.");
            assertThat(reply).contains("Escribe \"borrar último\" si fue un error.");
        });
    }

    @Test
    void falloAlEnviarConfirmacionNoDeshaceMovimientoYRegistraErrorEnLogs(CapturedOutput output)
            throws Exception {
        TestUserSession user = createAuthenticatedUser("Mario FailSend", "wa-tx-sendfail@monei.app", "MoneiSegura123!");
        setupDefaultData(user, "Efectivo", "100000.00");
        linkUserPhone(user, "573006669988");

        fakeWhatsAppClient.failNextSend("Meta 503 temporal");

        String messageId = "wamid.tx.sendfail." + UUID.randomUUID();
        assertThat(sendSignedIncomingText(messageId, "573006669988", "gasté 25000 en almuerzo").statusCode())
                .isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            WhatsAppMessage msg = messageRepository.findByMessageId(messageId).orElseThrow();
            assertThat(msg.getTransactionId()).isNotNull();
            assertThat(output.getAll()).contains("Error al enviar confirmación de WhatsApp");
        });

        assertThat(fakeWhatsAppClient.getSentMessages()).isEmpty();
        assertThat(getTransactions(user.accessToken()).content()).hasSize(1);
        assertThat(getAccounts(user.accessToken()).accounts().getFirst().balance())
                .isEqualByComparingTo("75000.00");
        assertThat(output.getAll()).doesNotContain("+573006669988");
        assertThat(output.getAll()).doesNotContain("573006669988");
        assertThat(output.getAll()).doesNotContain("25000");
    }

    private void updateSettings(String token, Map<String, Object> body) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<Map> response = restTemplate.exchange(
                "/api/v1/settings",
                HttpMethod.PATCH,
                new HttpEntity<>(body, headers),
                Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private void setupDefaultData(TestUserSession user, String accountName, String initialBalance) {
        createAccount(user.accessToken(), accountName, "CASH", initialBalance);
        categorySeeder.onUserVerified(new UserVerifiedEvent(user.userId(), user.email()));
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

    private AccountsListResponse getAccounts(String token) {
        ResponseEntity<AccountsListResponse> response = restTemplate.exchange(
                "/api/v1/accounts",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                AccountsListResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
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
