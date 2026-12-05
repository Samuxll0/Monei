package com.monei.stats;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.stats.dto.CategoryComparisonItemResponse;
import com.monei.stats.dto.MonthlySummaryResponse;
import com.monei.stats.dto.PeriodComparisonResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.ZoneId;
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

class StatsComparisonIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void comparesCurrentAgainstPreviousAcrossAllStatesGroupsSubcategoriesExcludesTransfersAndMatchesSummary() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "900000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");

        Long foodParentId = createCategory(userA.accessToken(), "Alimentación Hogar", "EXPENSE", "#F97316", "utensils", null);
        Long restaurantsChildId = createCategory(userA.accessToken(), "Restaurantes", "EXPENSE", "#EF4444", "utensils", foodParentId);
        Long transportId = createCategory(userA.accessToken(), "Movilidad", "EXPENSE", "#3B82F6", "car", null);
        Long healthId = createCategory(userA.accessToken(), "Salud Test", "EXPENSE", "#10B981", "heart-pulse", null);
        Long travelId = createCategory(userA.accessToken(), "Viajes Test", "EXPENSE", "#0284C7", "plane", null);
        Long internetId = createCategory(userA.accessToken(), "Internet Test", "EXPENSE", "#8B5CF6", "smartphone", null);
        Long salaryId = createCategory(userA.accessToken(), "Salario Test", "INCOME", "#10B981", "briefcase", null);

        // Fuera de la ventana (noviembre 2025 y febrero 2026)
        createExpense(userA.accessToken(), cashId, foodParentId, "99000.00", "2025-11-30");
        createExpense(userA.accessToken(), cashId, foodParentId, "88000.00", "2026-02-01");

        // 2025-12 (mes anterior)
        createExpense(userA.accessToken(), cashId, foodParentId, "100000.00", "2025-12-01");
        createExpense(userA.accessToken(), cashId, restaurantsChildId, "100000.00", "2025-12-15");
        createExpense(userA.accessToken(), cashId, transportId, "200000.00", "2025-12-20");
        createExpense(userA.accessToken(), cashId, travelId, "60000.00", "2025-12-22");
        createExpense(userA.accessToken(), bankId, internetId, "90000.00", "2025-12-31");

        // 2026-01 (mes elegido, cruce de año)
        createExpense(userA.accessToken(), cashId, foodParentId, "150000.00", "2026-01-01");
        createExpense(userA.accessToken(), cashId, restaurantsChildId, "100000.00", "2026-01-14");
        createExpense(userA.accessToken(), cashId, transportId, "150000.00", "2026-01-18");
        createExpense(userA.accessToken(), cashId, healthId, "80000.00", "2026-01-25");
        createExpense(userA.accessToken(), bankId, internetId, "90000.00", "2026-01-31");

        // Ingresos y transferencias en ambos meses (deben excluirse)
        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("500000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2025-12-10"));
        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("250000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-01-10"));

        ResponseEntity<PeriodComparisonResponse> response = getComparison(userA.accessToken(), "month=2026-01");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        PeriodComparisonResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.currentMonth()).isEqualTo("2026-01");
        assertThat(body.previousMonth()).isEqualTo("2025-12");
        assertThat(body.categories()).hasSize(5);

        // Sube (con agrupación de subcategoría en el padre)
        CategoryComparisonItemResponse food = body.categories().get(0);
        assertThat(food.categoryId()).isEqualTo(foodParentId);
        assertThat(food.name()).isEqualTo("Alimentación Hogar");
        assertThat(food.color()).isEqualTo("#F97316");
        assertThat(food.current()).isEqualByComparingTo("250000.00");
        assertThat(food.previous()).isEqualByComparingTo("200000.00");
        assertThat(food.differenceAmount()).isEqualByComparingTo("50000.00");
        assertThat(food.differencePercentage()).isEqualByComparingTo("25.0");

        // Baja
        CategoryComparisonItemResponse transport = body.categories().get(1);
        assertThat(transport.categoryId()).isEqualTo(transportId);
        assertThat(transport.current()).isEqualByComparingTo("150000.00");
        assertThat(transport.previous()).isEqualByComparingTo("200000.00");
        assertThat(transport.differenceAmount()).isEqualByComparingTo("-50000.00");
        assertThat(transport.differencePercentage()).isEqualByComparingTo("-25.0");

        // Sin cambio
        CategoryComparisonItemResponse internet = body.categories().get(2);
        assertThat(internet.categoryId()).isEqualTo(internetId);
        assertThat(internet.differenceAmount()).isEqualByComparingTo("0.00");
        assertThat(internet.differencePercentage()).isEqualByComparingTo("0.0");

        // Aparece (previous = 0 -> differencePercentage null)
        CategoryComparisonItemResponse health = body.categories().get(3);
        assertThat(health.categoryId()).isEqualTo(healthId);
        assertThat(health.current()).isEqualByComparingTo("80000.00");
        assertThat(health.previous()).isEqualByComparingTo("0.00");
        assertThat(health.differenceAmount()).isEqualByComparingTo("80000.00");
        assertThat(health.differencePercentage()).isNull();

        // Desaparece (current = 0 -> -100.0 %)
        CategoryComparisonItemResponse travel = body.categories().get(4);
        assertThat(travel.categoryId()).isEqualTo(travelId);
        assertThat(travel.current()).isEqualByComparingTo("0.00");
        assertThat(travel.previous()).isEqualByComparingTo("60000.00");
        assertThat(travel.differenceAmount()).isEqualByComparingTo("-60000.00");
        assertThat(travel.differencePercentage()).isEqualByComparingTo("-100.0");

        // Total: 570000 vs 550000 -> +20000 (+3.6 %)
        assertThat(body.total().current()).isEqualByComparingTo("570000.00");
        assertThat(body.total().previous()).isEqualByComparingTo("550000.00");
        assertThat(body.total().differenceAmount()).isEqualByComparingTo("20000.00");
        assertThat(body.total().differencePercentage()).isEqualByComparingTo("3.6");

        // Coherencia exacta con HU-7.1
        MonthlySummaryResponse currentSummary = getSummary(userA.accessToken(), "month=2026-01");
        MonthlySummaryResponse previousSummary = getSummary(userA.accessToken(), "month=2025-12");
        assertThat(body.total().current()).isEqualByComparingTo(currentSummary.expense());
        assertThat(body.total().previous()).isEqualByComparingTo(previousSummary.expense());
    }

    @Test
    void handlesEmptyMonthsAndPreviousZeroTotalWithoutError() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils", null);

        // Meses vacíos con mes explícito y por defecto
        ResponseEntity<PeriodComparisonResponse> emptyExplicit = getComparison(userA.accessToken(), "month=2025-04");
        assertThat(emptyExplicit.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emptyExplicit.getBody()).isNotNull();
        assertThat(emptyExplicit.getBody().categories()).isEmpty();
        assertThat(emptyExplicit.getBody().total().current()).isEqualByComparingTo("0.00");
        assertThat(emptyExplicit.getBody().total().previous()).isEqualByComparingTo("0.00");
        assertThat(emptyExplicit.getBody().total().differenceAmount()).isEqualByComparingTo("0.00");
        assertThat(emptyExplicit.getBody().total().differencePercentage()).isNull();

        YearMonth currentBogota = YearMonth.now(ZoneId.of("America/Bogota"));
        ResponseEntity<PeriodComparisonResponse> emptyDefault = getComparison(userA.accessToken(), null);
        assertThat(emptyDefault.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(emptyDefault.getBody()).isNotNull();
        assertThat(emptyDefault.getBody().currentMonth()).isEqualTo(currentBogota.toString());
        assertThat(emptyDefault.getBody().previousMonth()).isEqualTo(currentBogota.minusMonths(1).toString());

        // Solo gasto en el mes elegido (previous total = 0 -> total.differencePercentage = null)
        createExpense(userA.accessToken(), cashId, foodId, "45000.00", "2026-06-10");
        ResponseEntity<PeriodComparisonResponse> previousZero = getComparison(userA.accessToken(), "month=2026-06");
        assertThat(previousZero.getStatusCode()).isEqualTo(HttpStatus.OK);
        PeriodComparisonResponse previousZeroBody = previousZero.getBody();
        assertThat(previousZeroBody).isNotNull();
        assertThat(previousZeroBody.categories()).hasSize(1);
        assertThat(previousZeroBody.categories().get(0).differencePercentage()).isNull();
        assertThat(previousZeroBody.total().current()).isEqualByComparingTo("45000.00");
        assertThat(previousZeroBody.total().previous()).isEqualByComparingTo("0.00");
        assertThat(previousZeroBody.total().differenceAmount()).isEqualByComparingTo("45000.00");
        assertThat(previousZeroBody.total().differencePercentage()).isNull();
    }

    @Test
    void isolatesUsersAndRejectsUnauthenticatedAndInvalidMonth() {
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.getForEntity(
                "/api/v1/stats/comparison?month=2026-07",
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
        createExpense(userB.accessToken(), accountB, busB, "40000.00", "2026-06-12");
        createExpense(userB.accessToken(), accountB, busB, "30000.00", "2026-07-08");

        ResponseEntity<PeriodComparisonResponse> bResponse = getComparison(
                userB.accessToken(), "month=2026-07&userId=" + userA.userId());
        assertThat(bResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        PeriodComparisonResponse bBody = bResponse.getBody();
        assertThat(bBody).isNotNull();
        assertThat(bBody.categories()).hasSize(1);
        assertThat(bBody.categories().get(0).name()).isEqualTo("Bus Luis");
        assertThat(bBody.categories().get(0).current()).isEqualByComparingTo("30000.00");
        assertThat(bBody.categories().get(0).previous()).isEqualByComparingTo("40000.00");
        assertThat(bBody.total().differenceAmount()).isEqualByComparingTo("-10000.00");
        assertThat(bBody.total().differencePercentage()).isEqualByComparingTo("-25.0");

        ResponseEntity<PeriodComparisonResponse> cResponse = getComparison(userC.accessToken(), "month=2026-07");
        assertThat(cResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cResponse.getBody()).isNotNull();
        assertThat(cResponse.getBody().categories()).isEmpty();
        assertThat(cResponse.getBody().total().current()).isEqualByComparingTo("0.00");

        for (String query : new String[] {"month=2026-13", "month=abc", "month="}) {
            ResponseEntity<ApiErrorResponse> invalid = restTemplate.exchange(
                    "/api/v1/stats/comparison?" + query,
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    ApiErrorResponse.class);
            assertThat(invalid.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(invalid.getBody()).isNotNull();
            assertThat(invalid.getBody().code()).isEqualTo("VALIDATION_ERROR");
            assertThat(invalid.getBody().details()).isNotEmpty();
        }
    }

    private ResponseEntity<PeriodComparisonResponse> getComparison(String token, String query) {
        String url = query == null
                ? "/api/v1/stats/comparison"
                : "/api/v1/stats/comparison?" + query;
        return restTemplate.exchange(
                url,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                PeriodComparisonResponse.class);
    }

    private MonthlySummaryResponse getSummary(String token, String query) {
        ResponseEntity<MonthlySummaryResponse> response = restTemplate.exchange(
                "/api/v1/stats/summary?" + query,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                MonthlySummaryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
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
