package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.stats.dto.ExpenseByCategoryItemResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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

class StatsExpensesByCategoryIT extends AbstractTwoUserIntegrationTest {

    private static final ParameterizedTypeReference<List<ExpenseByCategoryItemResponse>> CATEGORY_LIST_TYPE =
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
    void groupsSubcategoriesIntoParentExcludesTransfersAndIncomeAndMatchesSummaryTotal() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");

        Long foodParentId = createCategory(userA.accessToken(), "Alimentación Hogar", "EXPENSE", "#F97316", "utensils", null);
        Long restaurantsChildId = createCategory(userA.accessToken(), "Restaurantes", "EXPENSE", "#EF4444", "utensils", foodParentId);
        Long marketChildId = createCategory(userA.accessToken(), "Supermercado", "EXPENSE", "#D97706", "shopping-bag", foodParentId);
        Long transportId = createCategory(userA.accessToken(), "Movilidad", "EXPENSE", "#3B82F6", "car", null);
        Long salaryId = createCategory(userA.accessToken(), "Salario Test", "INCOME", "#10B981", "briefcase", null);

        // Fuera del mes (marzo y mayo)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("90000.00"),
                "accountId", cashId,
                "categoryId", foodParentId,
                "occurredOn", "2026-03-31"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("70000.00"),
                "accountId", cashId,
                "categoryId", restaurantsChildId,
                "occurredOn", "2026-05-01"));

        // Gastos en abril en padre y dos subcategorías (bordes día 1 y 30)
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("20000.00"),
                "accountId", cashId,
                "categoryId", foodParentId,
                "occurredOn", "2026-04-01"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("45000.50"),
                "accountId", cashId,
                "categoryId", restaurantsChildId,
                "occurredOn", "2026-04-12"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("85000.25"),
                "accountId", bankId,
                "categoryId", marketChildId,
                "occurredOn", "2026-04-30"));

        // Gasto en otra categoría padre
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("50000.00"),
                "accountId", cashId,
                "categoryId", transportId,
                "occurredOn", "2026-04-18"));

        // Ingreso y transferencia dentro del mismo mes (deben excluirse)
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("400000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-15"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("150000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-04-20"));

        ResponseEntity<List<ExpenseByCategoryItemResponse>> response = getExpensesByCategory(
                userA.accessToken(), "month=2026-04");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<ExpenseByCategoryItemResponse> items = response.getBody();
        assertThat(items).isNotNull().hasSize(2);

        // Orden descendente y agrupación por padre con color del padre
        ExpenseByCategoryItemResponse first = items.get(0);
        assertThat(first.categoryId()).isEqualTo(foodParentId);
        assertThat(first.categoryIds()).containsExactly(foodParentId);
        assertThat(first.name()).isEqualTo("Alimentación Hogar");
        assertThat(first.color()).isEqualTo("#F97316");
        assertThat(first.amount()).isEqualByComparingTo("150000.75");
        assertThat(first.percentage()).isEqualByComparingTo("75.0");

        ExpenseByCategoryItemResponse second = items.get(1);
        assertThat(second.categoryId()).isEqualTo(transportId);
        assertThat(second.categoryIds()).containsExactly(transportId);
        assertThat(second.name()).isEqualTo("Movilidad");
        assertThat(second.color()).isEqualTo("#3B82F6");
        assertThat(second.amount()).isEqualByComparingTo("50000.00");
        assertThat(second.percentage()).isEqualByComparingTo("25.0");

        BigDecimal sumPercentages = items.stream()
                .map(ExpenseByCategoryItemResponse::percentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sumPercentages).isEqualByComparingTo("100.0");

        // Coherencia con el total de gastos de HU-7.1
        ResponseEntity<MonthlySummaryResponse> summaryResponse = restTemplate.exchange(
                "/api/v1/stats/summary?month=2026-04",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                MonthlySummaryResponse.class);
        assertThat(summaryResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summaryResponse.getBody()).isNotNull();

        BigDecimal sumAmounts = items.stream()
                .map(ExpenseByCategoryItemResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sumAmounts).isEqualByComparingTo(summaryResponse.getBody().expense());
    }

    @Test
    void groupsMoreThanSixCategoriesIntoTopFivePlusRestoAndRestoIdsFilterTransactions() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "2000000.00");

        Long cat1 = createCategory(userA.accessToken(), "C1 Arriendo", "EXPENSE", "#EF4444", "home", null);
        Long cat2 = createCategory(userA.accessToken(), "C2 Comida", "EXPENSE", "#F97316", "utensils", null);
        Long cat3 = createCategory(userA.accessToken(), "C3 Transporte", "EXPENSE", "#3B82F6", "car", null);
        Long cat4 = createCategory(userA.accessToken(), "C4 Salud", "EXPENSE", "#10B981", "heart-pulse", null);
        Long cat5 = createCategory(userA.accessToken(), "C5 Ocio", "EXPENSE", "#8B5CF6", "film", null);
        Long cat6 = createCategory(userA.accessToken(), "C6 Educación", "EXPENSE", "#0284C7", "graduation-cap", null);
        Long cat7 = createCategory(userA.accessToken(), "C7 Regalos", "EXPENSE", "#14B8A6", "gift", null);
        Long cat7Child = createCategory(userA.accessToken(), "Detalles", "EXPENSE", "#14B8A6", "gift", cat7);

        createExpense(userA.accessToken(), cashId, cat1, "400000.00", "2026-05-02");
        createExpense(userA.accessToken(), cashId, cat2, "250000.00", "2026-05-03");
        createExpense(userA.accessToken(), cashId, cat3, "150000.00", "2026-05-04");
        createExpense(userA.accessToken(), cashId, cat4, "100000.00", "2026-05-05");
        createExpense(userA.accessToken(), cashId, cat5, "60000.00", "2026-05-06");
        createExpense(userA.accessToken(), cashId, cat6, "25000.00", "2026-05-07");
        createExpense(userA.accessToken(), cashId, cat7Child, "15000.00", "2026-05-08");

        ResponseEntity<List<ExpenseByCategoryItemResponse>> response = getExpensesByCategory(
                userA.accessToken(), "month=2026-05");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<ExpenseByCategoryItemResponse> items = response.getBody();
        assertThat(items).isNotNull().hasSize(6);

        assertThat(items.subList(0, 5))
                .extracting(ExpenseByCategoryItemResponse::categoryId)
                .containsExactly(cat1, cat2, cat3, cat4, cat5);

        ExpenseByCategoryItemResponse resto = items.get(5);
        assertThat(resto.categoryId()).isNull();
        assertThat(resto.name()).isEqualTo("Resto");
        assertThat(resto.categoryIds()).containsExactly(cat6, cat7);
        assertThat(resto.amount()).isEqualByComparingTo("40000.00");
        assertThat(resto.percentage()).isEqualByComparingTo("4.0");

        BigDecimal totalPercentage = items.stream()
                .map(ExpenseByCategoryItemResponse::percentage)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(totalPercentage).isEqualByComparingTo("100.0");

        // Verificar que categoryIds de «Resto» filtra correctamente en /api/v1/transactions
        String joinedIds = resto.categoryIds().stream()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        ResponseEntity<PagedTransactionsResponse> filtered = restTemplate.exchange(
                "/api/v1/transactions?page=0&size=20&categoryIds=" + joinedIds + "&from=2026-05-01&to=2026-05-31",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                PagedTransactionsResponse.class);
        assertThat(filtered.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filtered.getBody()).isNotNull();
        assertThat(filtered.getBody().totalElements()).isEqualTo(2);
        assertThat(filtered.getBody().totals().expense()).isEqualByComparingTo(resto.amount());
    }

    @Test
    void returnsEmptyListWhenMonthHasNoExpensesEvenWithIncomeAndTransfers() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "500000.00");
        Long salaryId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase", null);

        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("300000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-06-10"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("100000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-06-12"));

        ResponseEntity<List<ExpenseByCategoryItemResponse>> juneResponse = getExpensesByCategory(
                userA.accessToken(), "month=2026-06");
        assertThat(juneResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(juneResponse.getBody()).isNotNull().isEmpty();

        ResponseEntity<List<ExpenseByCategoryItemResponse>> defaultMonthResponse = getExpensesByCategory(
                userA.accessToken(), null);
        assertThat(defaultMonthResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(defaultMonthResponse.getBody()).isNotNull().isEmpty();
    }

    @Test
    void isolatesUsersAndRejectsUnauthenticatedAndInvalidMonth() {
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.getForEntity(
                "/api/v1/stats/expenses-by-category?month=2026-07",
                ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticated.getBody()).isNotNull();
        assertThat(unauthenticated.getBody().code()).isEqualTo("UNAUTHORIZED");

        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");
        TestUserSession userC = createAuthenticatedUser("Marta Díaz", "marta@mail.com", "ClaveSegura789");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "500000.00");
        Long foodA = createCategory(userA.accessToken(), "Comida Ana", "EXPENSE", "#F97316", "utensils", null);
        createExpense(userA.accessToken(), accountA, foodA, "120000.00", "2026-07-05");

        Long accountB = createAccount(userB.accessToken(), "Efectivo Luis", "CASH", "200000.00");
        Long busB = createCategory(userB.accessToken(), "Bus Luis", "EXPENSE", "#3B82F6", "car", null);
        createExpense(userB.accessToken(), accountB, busB, "30000.00", "2026-07-08");

        ResponseEntity<List<ExpenseByCategoryItemResponse>> bResponse = getExpensesByCategory(
                userB.accessToken(), "month=2026-07&userId=" + userA.userId());
        assertThat(bResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(bResponse.getBody()).isNotNull().hasSize(1);
        assertThat(bResponse.getBody().get(0).name()).isEqualTo("Bus Luis");
        assertThat(bResponse.getBody().get(0).amount()).isEqualByComparingTo("30000.00");

        ResponseEntity<List<ExpenseByCategoryItemResponse>> cResponse = getExpensesByCategory(
                userC.accessToken(), "month=2026-07");
        assertThat(cResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cResponse.getBody()).isNotNull().isEmpty();

        for (String query : new String[] {"month=2026-13", "month=abc", "month="}) {
            ResponseEntity<ApiErrorResponse> invalid = restTemplate.exchange(
                    "/api/v1/stats/expenses-by-category?" + query,
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    ApiErrorResponse.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(invalid.getBody()).isNotNull();
            assertThat(invalid.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }
    }

    private ResponseEntity<List<ExpenseByCategoryItemResponse>> getExpensesByCategory(String token, String query) {
        String url = query == null
                ? "/api/v1/stats/expenses-by-category"
                : "/api/v1/stats/expenses-by-category?" + query;
        return restTemplate.exchange(
                url,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                CATEGORY_LIST_TYPE);
    }

    private void createExpense(String token, Long accountId, Long categoryId, String amount, String occurredOn) {
        createTransaction(token, Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal(amount),
                "accountId", accountId,
                "categoryId", categoryId,
                "occurredOn", occurredOn));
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

    private Long createCategory(
            String token, String name, String type, String color, String icon, Long parentId) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        Map<String, Object> body = parentId == null
                ? Map.of("name", name, "type", type, "color", color, "icon", icon)
                : Map.of("name", name, "parentId", parentId, "color", color, "icon", icon);
        ResponseEntity<CategoryResponse> response = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                CategoryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }
}
