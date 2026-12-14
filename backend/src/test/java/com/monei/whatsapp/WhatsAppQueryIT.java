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
import com.monei.common.Currency;
import com.monei.nlp.DateDetector;
import com.monei.stats.dto.MonthlySummaryResponse;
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
class WhatsAppQueryIT extends AbstractTwoUserIntegrationTest {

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

    @Autowired
    private ReplyFormatter replyFormatter;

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
    void comparaConsultasContraStatsYAccountsExcluyendoTransferenciasYArchivadasYNoCreaMovimientos(
            CapturedOutput output) throws Exception {
        TestUserSession user = createAuthenticatedUser("Ana Query", "wa-q-a@monei.app", "MoneiSegura123!");
        Long cashId = createAccount(user.accessToken(), "Efectivo", "CASH", "100000.00");
        Long nequiId = createAccount(user.accessToken(), "Nequi", "DIGITAL_WALLET", "50000.00");
        Long archivedId = createAccount(user.accessToken(), "Archivada", "BANK", "900000.00");
        jdbcTemplate.update("UPDATE accounts SET archived = TRUE WHERE id = ?", archivedId);

        categorySeeder.onUserVerified(new UserVerifiedEvent(user.userId(), user.email()));
        Long foodCatId = findCategoryId(user.userId(), CategoryType.EXPENSE, "Comida");
        Long salaryCatId = findCategoryId(user.userId(), CategoryType.INCOME, "Salario");

        MonthlySummaryResponse currentPeriod = getMonthlySummary(user.accessToken());
        LocalDate insidePeriod = currentPeriod.periodStart();

        createTransaction(user.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("200000.00"),
                "accountId", cashId,
                "categoryId", salaryCatId,
                "occurredOn", insidePeriod.toString(),
                "note", "Pago"));
        createTransaction(user.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("45000.00"),
                "accountId", nequiId,
                "categoryId", foodCatId,
                "occurredOn", insidePeriod.toString(),
                "note", "Almuerzo"));
        createTransaction(user.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("30000.00"),
                "accountId", cashId,
                "toAccountId", nequiId,
                "occurredOn", insidePeriod.toString(),
                "note", "Paso a Nequi"));

        MonthlySummaryResponse appSummary = getMonthlySummary(user.accessToken());
        AccountsListResponse appAccounts = getAccounts(user.accessToken());
        assertThat(appSummary.income()).isEqualByComparingTo("200000.00");
        assertThat(appSummary.expense()).isEqualByComparingTo("45000.00");
        assertThat(appSummary.balance()).isEqualByComparingTo("155000.00");
        assertThat(appAccounts.accounts()).hasSize(2);
        assertThat(appAccounts.summary().totalBalance()).isEqualByComparingTo("305000.00");

        linkUserPhone(user, "573001234567");

        assertThat(sendSignedIncomingText(
                "wamid.q.month1." + UUID.randomUUID(),
                "573001234567",
                "¿Cuánto llevo este mes?").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo(replyFormatter.formatMonthlySummary(appSummary, Currency.COP));
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.q.month2." + UUID.randomUUID(),
                "573001234567",
                "resumen").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo(replyFormatter.formatMonthlySummary(appSummary, Currency.COP));
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.q.bal1." + UUID.randomUUID(),
                "573001234567",
                "¿SALDO?").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).isEqualTo(replyFormatter.formatAllBalances(appAccounts, Currency.COP));
            assertThat(reply).contains("Efectivo: $270.000");
            assertThat(reply).contains("Nequi: $35.000");
            assertThat(reply).contains("Total: $305.000");
            assertThat(reply).doesNotContain("Archivada");
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.q.bal.nequi." + UUID.randomUUID(),
                "573001234567",
                "saldo nequi").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("💰 Saldo de Nequi: $35.000.");
        });

        assertThat(getTransactions(user.accessToken()).totalElements()).isEqualTo(3);

        String logs = output.getAll();
        assertThat(logs).doesNotContain("305000");
        assertThat(logs).doesNotContain("200000");
        assertThat(logs).doesNotContain("+573001234567");
        assertThat(logs).doesNotContain("573001234567");
    }

    @Test
    void respetaDiaDeInicioDelMesConfiguradoEnResumenPorWhatsapp() throws Exception {
        TestUserSession user = createAuthenticatedUser("Carlos Corte", "wa-q-cut@monei.app", "MoneiSegura123!");
        Long cashId = createAccount(user.accessToken(), "Efectivo", "CASH", "500000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(user.userId(), user.email()));
        Long foodCatId = findCategoryId(user.userId(), CategoryType.EXPENSE, "Comida");

        LocalDate todayBogota = LocalDate.now(DateDetector.APP_ZONE);
        int customStartDay = todayBogota.getDayOfMonth() >= 15 ? 15 : 20;
        updateSettings(user.accessToken(), Map.of("monthStartDay", customStartDay));

        MonthlySummaryResponse periodWindow = getMonthlySummary(user.accessToken());
        LocalDate beforeStart = periodWindow.periodStart().minusDays(2);
        LocalDate insideStart = periodWindow.periodStart();

        createTransaction(user.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("90000.00"),
                "accountId", cashId,
                "categoryId", foodCatId,
                "occurredOn", beforeStart.toString(),
                "note", "Fuera de corte"));
        createTransaction(user.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("30000.00"),
                "accountId", cashId,
                "categoryId", foodCatId,
                "occurredOn", insideStart.toString(),
                "note", "Dentro de corte"));

        MonthlySummaryResponse expectedSummary = getMonthlySummary(user.accessToken());
        assertThat(expectedSummary.expense()).isEqualByComparingTo("30000.00");

        linkUserPhone(user, "573002223344");

        assertThat(sendSignedIncomingText(
                "wamid.q.cut." + UUID.randomUUID(),
                "573002223344",
                "cuanto llevo este mes").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo(replyFormatter.formatMonthlySummary(expectedSummary, Currency.COP));
        });
    }

    @Test
    void respondeUsuarioSinCuentasYCuentasConNumerosSinCrearMovimientos() throws Exception {
        TestUserSession userNoAccounts = createAuthenticatedUser(
                "Pedro Vacio", "wa-q-empty@monei.app", "MoneiSegura123!");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userNoAccounts.userId(), userNoAccounts.email()));
        linkUserPhone(userNoAccounts, "573005556677");

        assertThat(sendSignedIncomingText(
                "wamid.q.empty." + UUID.randomUUID(),
                "573005556677",
                "saldo").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .contains("Aún no tienes cuentas activas");
        });

        createAccount(userNoAccounts.accessToken(), "Cuenta 2", "CASH", "85000.00");
        fakeWhatsAppClient.clear();

        assertThat(sendSignedIncomingText(
                "wamid.q.num." + UUID.randomUUID(),
                "573005556677",
                "¿Saldo Cuenta 2?").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            assertThat(fakeWhatsAppClient.getLastMessage().orElseThrow().text())
                    .isEqualTo("💰 Saldo de Cuenta 2: $85.000.");
        });

        fakeWhatsAppClient.clear();
        assertThat(sendSignedIncomingText(
                "wamid.q.missing." + UUID.randomUUID(),
                "573005556677",
                "saldo inexistente").statusCode()).isEqualTo(200);
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(1);
            String reply = fakeWhatsAppClient.getLastMessage().orElseThrow().text();
            assertThat(reply).contains("No encontré una cuenta activa");
            assertThat(reply).contains("Cuenta 2");
        });

        assertThat(getTransactions(userNoAccounts.accessToken()).totalElements()).isZero();
    }

    @Test
    void pruebaDosUsuariosAislaConsultasEntreUsuarios() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana A", "wa-q-two-a@monei.app", "MoneiSegura123!");
        TestUserSession userB = createAuthenticatedUser("Luis B", "wa-q-two-b@monei.app", "MoneiSegura123!");

        createAccount(userA.accessToken(), "Efectivo A", "CASH", "200000.00");
        createAccount(userB.accessToken(), "Nequi B", "DIGITAL_WALLET", "750000.00");
        categorySeeder.onUserVerified(new UserVerifiedEvent(userA.userId(), userA.email()));
        categorySeeder.onUserVerified(new UserVerifiedEvent(userB.userId(), userB.email()));
        linkUserPhone(userA, "573001112233");
        linkUserPhone(userB, "573004445566");

        assertThat(sendSignedIncomingText(
                "wamid.q.twoa." + UUID.randomUUID(),
                "573001112233",
                "saldo").statusCode()).isEqualTo(200);
        assertThat(sendSignedIncomingText(
                "wamid.q.twob." + UUID.randomUUID(),
                "573004445566",
                "saldo").statusCode()).isEqualTo(200);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeWhatsAppClient.getSentMessages()).hasSize(2));

        assertThat(fakeWhatsAppClient.getSentMessages())
                .anySatisfy(msg -> {
                    assertThat(msg.toE164()).isEqualTo("+573001112233");
                    assertThat(msg.text()).contains("Efectivo A: $200.000");
                    assertThat(msg.text()).doesNotContain("Nequi B");
                    assertThat(msg.text()).doesNotContain("750.000");
                })
                .anySatisfy(msg -> {
                    assertThat(msg.toE164()).isEqualTo("+573004445566");
                    assertThat(msg.text()).contains("Nequi B: $750.000");
                    assertThat(msg.text()).doesNotContain("Efectivo A");
                    assertThat(msg.text()).doesNotContain("200.000");
                });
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

    private Long findCategoryId(Long userId, CategoryType type, String name) {
        return categoryRepository.findAllByUserIdAndTypeOrdered(userId, type).stream()
                .filter(c -> name.equals(c.getName()))
                .findFirst()
                .orElseThrow()
                .getId();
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

    private void createTransaction(String token, Map<String, Object> body) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<TransactionResponse> response = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                TransactionResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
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

    private MonthlySummaryResponse getMonthlySummary(String token) {
        ResponseEntity<MonthlySummaryResponse> response = restTemplate.exchange(
                "/api/v1/stats/summary",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                MonthlySummaryResponse.class);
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
