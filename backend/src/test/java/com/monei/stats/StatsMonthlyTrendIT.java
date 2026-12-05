package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.MonthlyTrendItemResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class StatsMonthlyTrendIT extends AbstractTwoUserIntegrationTest {

    private static final ParameterizedTypeReference<List<MonthlyTrendItemResponse>> TREND_LIST_TYPE =
            new ParameterizedTypeReference<>() {};

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void returnsSixMonthsWithGapsAcrossYearBoundaryExcludesTransfersAndMatchesSummary() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils");
        Long salaryId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        // Fuera de la ventana (antes de 2025-09 y después de 2026-02)
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("700000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2025-08-31"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("190000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-03-01"));

        // 2025-09: ingreso y gasto
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("500000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2025-09-01"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("125000.40"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2025-09-30"));

        // 2025-10: solo transferencia (debe aparecer 0.00 y 0.00)
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("300000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2025-10-15"));

        // 2025-11: solo ingreso
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("420000.25"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2025-11-12"));

        // 2025-12: borde fin de año + transferencia excluida
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("95000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2025-12-31"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("200000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2025-12-20"));

        // 2026-01: sin movimientos (hueco de cambio de año)

        // 2026-02: borde primer día e ingreso + gasto
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("610000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-02-01"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("210000.60"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-02-28"));

        ResponseEntity<List<MonthlyTrendItemResponse>> response = getMonthlyTrend(
                userA.accessToken(), "month=2026-02");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<MonthlyTrendItemResponse> items = response.getBody();
        assertThat(items).isNotNull().hasSize(6);

        assertThat(items)
                .extracting(MonthlyTrendItemResponse::month)
                .containsExactly("2025-09", "2025-10", "2025-11", "2025-12", "2026-01", "2026-02");

        assertThat(items.get(0).income()).isEqualByComparingTo("500000.00");
        assertThat(items.get(0).expense()).isEqualByComparingTo("125000.40");

        assertThat(items.get(1).income()).isEqualByComparingTo("0.00");
        assertThat(items.get(1).expense()).isEqualByComparingTo("0.00");

        assertThat(items.get(2).income()).isEqualByComparingTo("420000.25");
        assertThat(items.get(2).expense()).isEqualByComparingTo("0.00");

        assertThat(items.get(3).income()).isEqualByComparingTo("0.00");
        assertThat(items.get(3).expense()).isEqualByComparingTo("95000.00");

        assertThat(items.get(4).income()).isEqualByComparingTo("0.00");
        assertThat(items.get(4).expense()).isEqualByComparingTo("0.00");

        assertThat(items.get(5).income()).isEqualByComparingTo("610000.00");
        assertThat(items.get(5).expense()).isEqualByComparingTo("210000.60");

        // Cada mes coincide exactamente con GET /api/v1/stats/summary (HU-7.1)
        for (MonthlyTrendItemResponse item : items) {
            ResponseEntity<MonthlySummaryResponse> summaryResponse = restTemplate.exchange(
                    "/api/v1/stats/summary?month=" + item.month(),
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    MonthlySummaryResponse.class);
            assertThat(summaryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
            MonthlySummaryResponse summary = summaryResponse.getBody();
            assertThat(summary).isNotNull();
            assertThat(item.income()).isEqualByComparingTo(summary.income());
            assertThat(item.expense()).isEqualByComparingTo(summary.expense());
        }
    }

    @Test
    void returnsSixZeroMonthsForNewUserWithExplicitAndDefaultMonth() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<List<MonthlyTrendItemResponse>> explicitResponse = getMonthlyTrend(
                userA.accessToken(), "month=2026-03");
        assertThat(explicitResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<MonthlyTrendItemResponse> explicitItems = explicitResponse.getBody();
        assertThat(explicitItems).isNotNull().hasSize(6);
        assertThat(explicitItems)
                .extracting(MonthlyTrendItemResponse::month)
                .containsExactly("2025-10", "2025-11", "2025-12", "2026-01", "2026-02", "2026-03");
        assertThat(explicitItems).allSatisfy(item -> {
            assertThat(item.income()).isEqualByComparingTo("0.00");
            assertThat(item.expense()).isEqualByComparingTo("0.00");
        });

        YearMonth currentBogota = YearMonth.now(ZoneId.of("America/Bogota"));
        ResponseEntity<List<MonthlyTrendItemResponse>> defaultResponse = getMonthlyTrend(
                userA.accessToken(), null);
        assertThat(defaultResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<MonthlyTrendItemResponse> defaultItems = defaultResponse.getBody();
        assertThat(defaultItems).isNotNull().hasSize(6);
        assertThat(defaultItems.get(5).month()).isEqualTo(currentBogota.toString());
        assertThat(defaultItems.get(0).month()).isEqualTo(currentBogota.minusMonths(5).toString());
    }

    @Test
    void isolatesUsersAndRejectsUnauthenticatedAndInvalidMonth() {
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.getForEntity(
                "/api/v1/stats/monthly-trend?month=2026-07",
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

        // Incluso enviando userId de A en query string, B solo ve sus propios totales
        ResponseEntity<List<MonthlyTrendItemResponse>> bResponse = getMonthlyTrend(
                userB.accessToken(), "month=2026-07&userId=" + userA.userId());
        assertThat(bResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<MonthlyTrendItemResponse> bItems = bResponse.getBody();
        assertThat(bItems).isNotNull().hasSize(6);
        assertThat(bItems.get(5).month()).isEqualTo("2026-07");
        assertThat(bItems.get(5).income()).isEqualByComparingTo("0.00");
        assertThat(bItems.get(5).expense()).isEqualByComparingTo("35000.00");
        assertThat(bItems.subList(0, 5)).allSatisfy(item -> {
            assertThat(item.income()).isEqualByComparingTo("0.00");
            assertThat(item.expense()).isEqualByComparingTo("0.00");
        });

        // Usuario C sin movimientos recibe 6 meses con ceros
        ResponseEntity<List<MonthlyTrendItemResponse>> cResponse = getMonthlyTrend(
                userC.accessToken(), "month=2026-07");
        assertThat(cResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cResponse.getBody()).isNotNull().hasSize(6).allSatisfy(item -> {
            assertThat(item.income()).isEqualByComparingTo("0.00");
            assertThat(item.expense()).isEqualByComparingTo("0.00");
        });

        for (String query : new String[] {"month=2026-13", "month=abc", "month="}) {
            ResponseEntity<ApiErrorResponse> invalid = restTemplate.exchange(
                    "/api/v1/stats/monthly-trend?" + query,
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    ApiErrorResponse.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(invalid.getBody()).isNotNull();
            assertThat(invalid.getBody().code()).isEqualTo("VALIDATION_ERROR");
            assertThat(invalid.getBody().details()).isNotEmpty();
        }
    }

    private ResponseEntity<List<MonthlyTrendItemResponse>> getMonthlyTrend(String token, String query) {
        String url = query == null
                ? "/api/v1/stats/monthly-trend"
                : "/api/v1/stats/monthly-trend?" + query;
        return restTemplate.exchange(
                url,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                TREND_LIST_TYPE);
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
