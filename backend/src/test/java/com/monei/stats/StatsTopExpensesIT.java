package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.TopExpenseCategoryItemResponse;
import com.monei.stats.dto.TopExpenseTransactionItemResponse;
import com.monei.stats.dto.TopExpensesResponse;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class StatsTopExpensesIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void returnsTopFiveTransactionsAndCategoriesGroupingSubcategoriesAndExcludingIncomeTransfersAndOutsideDates() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "5000000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "5000000.00");

        Long housingId = createCategory(userA.accessToken(), "Vivienda Top", "EXPENSE", "#EF4444", "home", null);
        Long foodParentId = createCategory(userA.accessToken(), "Alimentación Top", "EXPENSE", "#F97316", "utensils", null);
        Long restaurantChildId = createCategory(userA.accessToken(), "Restaurantes", "EXPENSE", "#EF4444", "coffee", foodParentId);
        Long transportId = createCategory(userA.accessToken(), "Transporte Top", "EXPENSE", "#3B82F6", "car", null);
        Long healthId = createCategory(userA.accessToken(), "Salud Top", "EXPENSE", "#10B981", "heart-pulse", null);
        Long leisureId = createCategory(userA.accessToken(), "Ocio Top", "EXPENSE", "#8B5CF6", "film", null);
        Long educationId = createCategory(userA.accessToken(), "Educación Top", "EXPENSE", "#0284C7", "graduation-cap", null);
        Long salaryId = createCategory(userA.accessToken(), "Salario Top", "INCOME", "#10B981", "briefcase", null);

        // Movimientos fuera de la ventana (deben excluirse)
        createExpense(userA.accessToken(), cashId, housingId, "990000.00", "2026-03-31", "Fuera antes");
        createExpense(userA.accessToken(), cashId, housingId, "980000.00", "2026-05-01", "Fuera después");

        // Ingreso y transferencia mayores que todos los gastos (deben excluirse)
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("2500000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-05",
                "note", "Salario mes"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("1800000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-04-06",
                "note", "Traslado"));

        // Gastos en abril (incluyendo día 1 y día 30) en 6 categorías padre
        Long txRent = createExpense(userA.accessToken(), bankId, housingId, "600000.00", "2026-04-01", "Arriendo").id();
        Long txFlight = createExpense(userA.accessToken(), bankId, leisureId, "320000.00", "2026-04-12", "Concierto").id();
        Long txDinner = createExpense(userA.accessToken(), cashId, restaurantChildId, "250000.00", "2026-04-20", "Cena especial").id();
        Long txMarket = createExpense(userA.accessToken(), cashId, foodParentId, "210000.00", "2026-04-15", "Mercado").id();
        Long txHealth = createExpense(userA.accessToken(), bankId, healthId, "180000.00", "2026-04-30", "Odontología").id();
        createExpense(userA.accessToken(), cashId, transportId, "120000.00", "2026-04-10", "Gasolina");
        createExpense(userA.accessToken(), cashId, transportId, "90000.00", "2026-04-22", "Peajes");
        createExpense(userA.accessToken(), cashId, educationId, "50000.00", "2026-04-11", "Libro");

        ResponseEntity<TopExpensesResponse> response = getTopExpenses(userA.accessToken(), "month=2026-04");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        TopExpensesResponse body = response.getBody();
        assertThat(body).isNotNull();

        assertThat(body.topTransactions()).hasSize(5);
        assertThat(body.topTransactions())
                .extracting(TopExpenseTransactionItemResponse::id)
                .containsExactly(txRent, txFlight, txDinner, txMarket, txHealth);

        TopExpenseTransactionItemResponse subcatTx = body.topTransactions().get(2);
        assertThat(subcatTx.categoryId()).isEqualTo(restaurantChildId);
        assertThat(subcatTx.categoryName()).isEqualTo("Restaurantes");
        assertThat(subcatTx.categoryParentName()).isEqualTo("Alimentación Top");
        assertThat(subcatTx.accountId()).isEqualTo(cashId);
        assertThat(subcatTx.accountName()).isEqualTo("Efectivo");
        assertThat(subcatTx.note()).isEqualTo("Cena especial");

        // Top 5 categorías padre: Vivienda(600k), Alimentación(460k), Ocio(320k), Transporte(210k), Salud(180k)
        // Educación (50k) queda fuera
        assertThat(body.topCategories()).hasSize(5);
        assertThat(body.topCategories())
                .extracting(TopExpenseCategoryItemResponse::categoryId)
                .containsExactly(housingId, foodParentId, leisureId, transportId, healthId);
        assertThat(body.topCategories().get(1).amount()).isEqualByComparingTo("460000.00");
        assertThat(body.topCategories().get(1).transactionCount()).isEqualTo(2L);
        assertThat(body.topCategories().get(3).amount()).isEqualByComparingTo("210000.00");
        assertThat(body.topCategories().get(3).transactionCount()).isEqualTo(2L);
    }

    @Test
    void breaksTiesDeterministicallyByMostRecentDateAndThenId() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "2000000.00");

        Long catFirst = createCategory(userA.accessToken(), "Cat Primero", "EXPENSE", "#EF4444", "home", null);
        Long catSecond = createCategory(userA.accessToken(), "Cat Segundo", "EXPENSE", "#F97316", "utensils", null);
        Long catOlder = createCategory(userA.accessToken(), "Cat Antigua", "EXPENSE", "#3B82F6", "car", null);

        // Mismo monto (100000.00): distinta fecha y misma fecha con distinto id
        Long txOlder = createExpense(userA.accessToken(), cashId, catOlder, "100000.00", "2026-05-05", "Viejo").id();
        Long txSameDayFirst = createExpense(userA.accessToken(), cashId, catFirst, "100000.00", "2026-05-20", "Mismo día 1").id();
        Long txSameDaySecond = createExpense(userA.accessToken(), cashId, catSecond, "100000.00", "2026-05-20", "Mismo día 2").id();

        ResponseEntity<TopExpensesResponse> response = getTopExpenses(userA.accessToken(), "month=2026-05");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        TopExpensesResponse body = response.getBody();
        assertThat(body).isNotNull();

        // Empates de movimientos: fecha más reciente primero (2026-05-20 antes que 2026-05-05) y luego id DESC
        assertThat(body.topTransactions())
                .extracting(TopExpenseTransactionItemResponse::id)
                .containsExactly(txSameDaySecond, txSameDayFirst, txOlder);

        // Empates de categorías (100000.00 cada una): fecha más reciente primero y luego categoryId DESC
        assertThat(body.topCategories())
                .extracting(TopExpenseCategoryItemResponse::categoryId)
                .containsExactly(catSecond, catFirst, catOlder);
    }

    @Test
    void returnsFewerThanFiveElementsAndMatchesSummaryAndFilteredTransactions() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "900000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida Parcial", "EXPENSE", "#F97316", "utensils", null);
        Long busId = createCategory(userA.accessToken(), "Bus Parcial", "EXPENSE", "#3B82F6", "car", null);

        Long tx1 = createExpense(userA.accessToken(), cashId, foodId, "85000.00", "2026-06-10", "Almuerzo").id();
        Long tx2 = createExpense(userA.accessToken(), cashId, busId, "25000.00", "2026-06-12", "Pasaje").id();

        ResponseEntity<TopExpensesResponse> response = getTopExpenses(userA.accessToken(), "month=2026-06");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        TopExpensesResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.topTransactions())
                .extracting(TopExpenseTransactionItemResponse::id)
                .containsExactly(tx1, tx2);
        assertThat(body.topCategories())
                .extracting(TopExpenseCategoryItemResponse::categoryId)
                .containsExactly(foodId, busId);

        // Coherencia con HU-7.1
        ResponseEntity<MonthlySummaryResponse> summary = restTemplate.exchange(
                "/api/v1/stats/summary?month=2026-06",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                MonthlySummaryResponse.class);
        assertThat(summary.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(summary.getBody()).isNotNull();
        BigDecimal topCategoriesSum = body.topCategories().stream()
                .map(TopExpenseCategoryItemResponse::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(topCategoriesSum).isEqualByComparingTo(summary.getBody().expense());

        // Coherencia con el listado filtrado al tocar una categoría (HU-6.2)
        ResponseEntity<PagedTransactionsResponse> filtered = restTemplate.exchange(
                "/api/v1/transactions?page=0&size=20&categoryIds=" + foodId + "&from=2026-06-01&to=2026-06-30",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                PagedTransactionsResponse.class);
        assertThat(filtered.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(filtered.getBody()).isNotNull();
        assertThat(filtered.getBody().totalElements()).isEqualTo(1);
        assertThat(filtered.getBody().totals().expense()).isEqualByComparingTo(body.topCategories().get(0).amount());
    }

    @Test
    void returnsEmptyListsForEmptyMonthOrMonthWithOnlyIncomeAndTransfersAndSupportsDefaultMonth() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "500000.00");
        Long salaryId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase", null);

        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("350000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-07-08"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("100000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-07-09"));

        ResponseEntity<TopExpensesResponse> emptyWithOtherTypes = getTopExpenses(userA.accessToken(), "month=2026-07");
        assertThat(emptyWithOtherTypes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emptyWithOtherTypes.getBody()).isNotNull();
        assertThat(emptyWithOtherTypes.getBody().topTransactions()).isEmpty();
        assertThat(emptyWithOtherTypes.getBody().topCategories()).isEmpty();

        ResponseEntity<TopExpensesResponse> defaultMonth = getTopExpenses(userA.accessToken(), null);
        assertThat(defaultMonth.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(defaultMonth.getBody()).isNotNull();
        assertThat(defaultMonth.getBody().topTransactions()).isEmpty();
        assertThat(defaultMonth.getBody().topCategories()).isEmpty();
    }

    @Test
    void isolatesUsersAndRejectsUnauthenticatedAndInvalidMonth() {
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.getForEntity(
                "/api/v1/stats/top-expenses?month=2026-08",
                ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticated.getBody()).isNotNull();
        assertThat(unauthenticated.getBody().code()).isEqualTo("UNAUTHORIZED");

        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");
        TestUserSession userC = createAuthenticatedUser("Marta Díaz", "marta@mail.com", "ClaveSegura789");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "500000.00");
        Long foodA = createCategory(userA.accessToken(), "Comida Ana", "EXPENSE", "#F97316", "utensils", null);
        createExpense(userA.accessToken(), accountA, foodA, "150000.00", "2026-08-05", "Cena Ana");

        Long accountB = createAccount(userB.accessToken(), "Efectivo Luis", "CASH", "200000.00");
        Long busB = createCategory(userB.accessToken(), "Bus Luis", "EXPENSE", "#3B82F6", "car", null);
        Long txB = createExpense(userB.accessToken(), accountB, busB, "30000.00", "2026-08-08", "Pasaje Luis").id();

        ResponseEntity<TopExpensesResponse> bResponse = getTopExpenses(
                userB.accessToken(), "month=2026-08&userId=" + userA.userId());
        assertThat(bResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        TopExpensesResponse bBody = bResponse.getBody();
        assertThat(bBody).isNotNull();
        assertThat(bBody.topTransactions()).hasSize(1);
        assertThat(bBody.topTransactions().get(0).id()).isEqualTo(txB);
        assertThat(bBody.topTransactions().get(0).note()).isEqualTo("Pasaje Luis");
        assertThat(bBody.topCategories()).hasSize(1);
        assertThat(bBody.topCategories().get(0).name()).isEqualTo("Bus Luis");
        assertThat(bBody.topCategories().get(0).amount()).isEqualByComparingTo("30000.00");

        ResponseEntity<TopExpensesResponse> cResponse = getTopExpenses(userC.accessToken(), "month=2026-08");
        assertThat(cResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cResponse.getBody()).isNotNull();
        assertThat(cResponse.getBody().topTransactions()).isEmpty();
        assertThat(cResponse.getBody().topCategories()).isEmpty();

        for (String query : new String[] {"month=2026-13", "month=abc", "month="}) {
            ResponseEntity<ApiErrorResponse> invalid = restTemplate.exchange(
                    "/api/v1/stats/top-expenses?" + query,
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    ApiErrorResponse.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(invalid.getBody()).isNotNull();
            assertThat(invalid.getBody().code()).isEqualTo("VALIDATION_ERROR");
            assertThat(invalid.getBody().details()).isNotEmpty();
        }
    }

    private ResponseEntity<TopExpensesResponse> getTopExpenses(String token, String query) {
        String url = query == null
                ? "/api/v1/stats/top-expenses"
                : "/api/v1/stats/top-expenses?" + query;
        return restTemplate.exchange(
                url,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                TopExpensesResponse.class);
    }

    private TransactionResponse createExpense(
            String token, Long accountId, Long categoryId, String amount, String occurredOn, String note) {
        return createTransaction(token, Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal(amount),
                "accountId", accountId,
                "categoryId", categoryId,
                "occurredOn", occurredOn,
                "note", note));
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
