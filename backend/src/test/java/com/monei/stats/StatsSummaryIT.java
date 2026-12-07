package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.Currency;
import com.monei.common.error.ApiErrorResponse;
import com.monei.stats.dto.ExpenseByCategoryItemResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.TopExpensesResponse;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class StatsSummaryIT extends AbstractTwoUserIntegrationTest {

    @LocalServerPort
    private int port;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void returnsSummaryExcludingTransfersAndIncludingMonthBoundaries() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");

        Long foodId = createCategory(userA.accessToken(), "Alimentación", "EXPENSE", "#F97316", "utensils");
        Long salaryId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        // Fuera del mes (día anterior)
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("500000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-03-31",
                "note", "Ingreso marzo"));

        // Primer día del mes (incluido)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("42500.25"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-01",
                "note", "Desayuno borde inicio"));

        // Ingreso dentro del mes
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("150000.50"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-15",
                "note", "Pago quincenal"));

        // Transferencia dentro del mes (excluida de ingresos y gastos)
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("300000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-04-20",
                "note", "Traslado a efectivo"));

        // Último día del mes (incluido)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("17499.75"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-30",
                "note", "Cena borde fin"));

        // Fuera del mes (día siguiente)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("99000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-05-01",
                "note", "Gasto mayo"));

        ResponseEntity<MonthlySummaryResponse> response = getSummary(userA.accessToken(), "month=2026-04");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        MonthlySummaryResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.periodStart()).isEqualTo("2026-04-01");
        assertThat(body.periodEnd()).isEqualTo("2026-04-30");
        assertThat(body.income()).isEqualByComparingTo("150000.50");
        assertThat(body.expense()).isEqualByComparingTo("60000.00");
        assertThat(body.balance()).isEqualByComparingTo("90000.50");
        assertThat(body.currency()).isEqualTo(Currency.COP);
    }

    @Test
    void returnsZerosForEmptyMonthAndNegativeBalanceWhenExpensesExceedIncome() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long foodId = createCategory(userA.accessToken(), "Alimentación", "EXPENSE", "#F97316", "utensils");
        Long salaryId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        // Mes sin movimientos -> ceros sin error
        ResponseEntity<MonthlySummaryResponse> emptyMonth = getSummary(userA.accessToken(), "month=2025-02");
        assertThat(emptyMonth.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emptyMonth.getBody()).isNotNull();
        assertThat(emptyMonth.getBody().periodStart()).isEqualTo("2025-02-01");
        assertThat(emptyMonth.getBody().periodEnd()).isEqualTo("2025-02-28");
        assertThat(emptyMonth.getBody().income()).isEqualByComparingTo("0.00");
        assertThat(emptyMonth.getBody().expense()).isEqualByComparingTo("0.00");
        assertThat(emptyMonth.getBody().balance()).isEqualByComparingTo("0.00");
        assertThat(emptyMonth.getBody().currency()).isEqualTo(Currency.COP);

        // Mes con balance negativo
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("50000.00"),
                "accountId", cashId,
                "categoryId", salaryId,
                "occurredOn", "2026-05-10"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("125000.40"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-05-12"));

        ResponseEntity<MonthlySummaryResponse> negativeMonth = getSummary(userA.accessToken(), "month=2026-05");
        assertThat(negativeMonth.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(negativeMonth.getBody()).isNotNull();
        assertThat(negativeMonth.getBody().income()).isEqualByComparingTo("50000.00");
        assertThat(negativeMonth.getBody().expense()).isEqualByComparingTo("125000.40");
        assertThat(negativeMonth.getBody().balance()).isEqualByComparingTo("-75000.40");

        // Sin parámetro month -> usa el mes actual en America/Bogota
        YearMonth currentBogota = YearMonth.now(ZoneId.of("America/Bogota"));
        ResponseEntity<MonthlySummaryResponse> defaultMonth = getSummary(userA.accessToken(), null);
        assertThat(defaultMonth.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(defaultMonth.getBody()).isNotNull();
        assertThat(defaultMonth.getBody().periodStart()).isEqualTo(currentBogota.atDay(1));
        assertThat(defaultMonth.getBody().periodEnd()).isEqualTo(currentBogota.atEndOfMonth());
    }

    @Test
    void matchesTransactionsListTotalsForSameMonth() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "300000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "800000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils");
        Long salaryId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("210000.75"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-06-01"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("45000.25"),
                "accountId", cashId,
                "categoryId", salaryId,
                "occurredOn", "2026-06-30"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("82300.10"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-06-14"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("120000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-06-18"));

        MonthlySummaryResponse summary = getSummary(userA.accessToken(), "month=2026-06").getBody();
        assertThat(summary).isNotNull();

        ResponseEntity<PagedTransactionsResponse> listResponse = restTemplate.exchange(
                "/api/v1/transactions?page=0&size=20&from=" + summary.periodStart() + "&to=" + summary.periodEnd(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                PagedTransactionsResponse.class);
        assertThat(listResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        PagedTransactionsResponse listBody = listResponse.getBody();
        assertThat(listBody).isNotNull();
        assertThat(listBody.totals()).isNotNull();

        assertThat(summary.income()).isEqualByComparingTo(listBody.totals().income());
        assertThat(summary.expense()).isEqualByComparingTo(listBody.totals().expense());
        assertThat(summary.balance()).isEqualByComparingTo(listBody.totals().net());
    }

    @Test
    void isolatesUsersAndRejectsUnauthenticatedRequests() {
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.getForEntity(
                "/api/v1/stats/summary?month=2026-07",
                ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticated.getBody()).isNotNull();
        assertThat(unauthenticated.getBody().code()).isEqualTo("UNAUTHORIZED");

        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");
        TestUserSession userC = createAuthenticatedUser("Marta Díaz", "marta@mail.com", "ClaveSegura789");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "500000.00");
        Long salaryA = createCategory(userA.accessToken(), "Sueldo Ana", "INCOME", "#10B981", "briefcase");
        Long foodA = createCategory(userA.accessToken(), "Comida Ana", "EXPENSE", "#F97316", "utensils");

        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("900000.00"),
                "accountId", accountA,
                "categoryId", salaryA,
                "occurredOn", "2026-07-05"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("100000.00"),
                "accountId", accountA,
                "categoryId", foodA,
                "occurredOn", "2026-07-10"));

        Long accountB = createAccount(userB.accessToken(), "Efectivo Luis", "CASH", "200000.00");
        Long foodB = createCategory(userB.accessToken(), "Comida Luis", "EXPENSE", "#F97316", "utensils");
        createTransaction(userB.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("35000.00"),
                "accountId", accountB,
                "categoryId", foodB,
                "occurredOn", "2026-07-08"));

        // Incluso enviando userId de A en query string, B solo obtiene sus propios totales
        MonthlySummaryResponse summaryB = getSummary(
                userB.accessToken(), "month=2026-07&userId=" + userA.userId()).getBody();
        assertThat(summaryB).isNotNull();
        assertThat(summaryB.income()).isEqualByComparingTo("0.00");
        assertThat(summaryB.expense()).isEqualByComparingTo("35000.00");
        assertThat(summaryB.balance()).isEqualByComparingTo("-35000.00");

        // Usuario C sin movimientos recibe ceros
        MonthlySummaryResponse summaryC = getSummary(userC.accessToken(), "month=2026-07").getBody();
        assertThat(summaryC).isNotNull();
        assertThat(summaryC.income()).isEqualByComparingTo("0.00");
        assertThat(summaryC.expense()).isEqualByComparingTo("0.00");
        assertThat(summaryC.balance()).isEqualByComparingTo("0.00");
    }

    @Test
    void rejectsInvalidMonthWith400ValidationError() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String query : new String[] {"month=2026-13", "month=2026-4", "month=invalido", "month="}) {
            ResponseEntity<ApiErrorResponse> response = restTemplate.exchange(
                    "/api/v1/stats/summary?" + query,
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    ApiErrorResponse.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
            assertThat(response.getBody().details()).isNotEmpty();
        }
    }

    @Test
    void respectsCustomMonthStartDayCrossingYearAndMatchesFilteredTransactions() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        HttpResponse<String> patchSettings = patchSettings(userA.accessToken(), "{\"monthStartDay\":15}");
        assertThat(patchSettings.statusCode()).isEqualTo(200);

        Long cashA = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankA = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");
        Long foodA = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils");
        Long salaryA = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        // Fuera del período diciembre (14 dic)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("25000.00"),
                "accountId", cashA,
                "categoryId", foodA,
                "occurredOn", "2026-12-14",
                "note", "Antes del inicio"));

        // Borde inicio período diciembre (15 dic)
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("800000.00"),
                "accountId", bankA,
                "categoryId", salaryA,
                "occurredOn", "2026-12-15",
                "note", "Salario inicio periodo"));

        // Transferencia dentro del período (excluida)
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("100000.00"),
                "accountId", bankA,
                "toAccountId", cashA,
                "occurredOn", "2026-12-20",
                "note", "Transferencia excluida"));

        // Borde fin período diciembre en enero (14 ene)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("65000.50"),
                "accountId", cashA,
                "categoryId", foodA,
                "occurredOn", "2027-01-14",
                "note", "Gasto 14 enero"));

        // Fuera del período diciembre (15 ene)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("90000.00"),
                "accountId", cashA,
                "categoryId", foodA,
                "occurredOn", "2027-01-15",
                "note", "Periodo enero"));

        MonthlySummaryResponse summaryA = getSummary(userA.accessToken(), "month=2026-12").getBody();
        assertThat(summaryA).isNotNull();
        assertThat(summaryA.periodStart()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(summaryA.periodEnd()).isEqualTo(LocalDate.of(2027, 1, 14));
        assertThat(summaryA.income()).isEqualByComparingTo("800000.00");
        assertThat(summaryA.expense()).isEqualByComparingTo("65000.50");
        assertThat(summaryA.balance()).isEqualByComparingTo("734999.50");

        ResponseEntity<PagedTransactionsResponse> filtered = restTemplate.exchange(
                "/api/v1/transactions?from=2026-12-15&to=2027-01-14",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                PagedTransactionsResponse.class);
        assertThat(filtered.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filtered.getBody()).isNotNull();
        assertThat(filtered.getBody().totals().income()).isEqualByComparingTo(summaryA.income());
        assertThat(filtered.getBody().totals().expense()).isEqualByComparingTo(summaryA.expense());
        assertThat(filtered.getBody().totals().net()).isEqualByComparingTo(summaryA.balance());

        ResponseEntity<ExpenseByCategoryItemResponse[]> byCategory = restTemplate.exchange(
                "/api/v1/stats/expenses-by-category?month=2026-12",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                ExpenseByCategoryItemResponse[].class);
        assertThat(byCategory.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(byCategory.getBody()).hasSize(1);
        assertThat(byCategory.getBody()[0].amount()).isEqualByComparingTo("65000.50");

        ResponseEntity<TopExpensesResponse> topExpenses = restTemplate.exchange(
                "/api/v1/stats/top-expenses?month=2026-12",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                TopExpensesResponse.class);
        assertThat(topExpenses.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(topExpenses.getBody()).isNotNull();
        assertThat(topExpenses.getBody().topTransactions()).hasSize(1);
        assertThat(topExpenses.getBody().topTransactions().getFirst().occurredOn())
                .isEqualTo(LocalDate.of(2027, 1, 14));

        // Usuario B mantiene día de inicio 1 (calendario 1 dic - 31 dic)
        MonthlySummaryResponse summaryB = getSummary(userB.accessToken(), "month=2026-12").getBody();
        assertThat(summaryB).isNotNull();
        assertThat(summaryB.periodStart()).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(summaryB.periodEnd()).isEqualTo(LocalDate.of(2026, 12, 31));
    }

    private HttpResponse<String> patchSettings(String accessToken, String jsonBody) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/settings"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private ResponseEntity<MonthlySummaryResponse> getSummary(String token, String query) {
        String url = query == null ? "/api/v1/stats/summary" : "/api/v1/stats/summary?" + query;
        return restTemplate.exchange(
                url,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                MonthlySummaryResponse.class);
    }

    private TransactionResponse createTransaction(String token, Map<String, Object> body) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<TransactionResponse> response = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                TransactionResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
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

    private Long createCategory(String token, String name, String type, String color, String icon) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<CategoryResponse> response = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(Map.of("name", name, "type", type, "color", color, "icon", icon), headers),
                CategoryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }
}
