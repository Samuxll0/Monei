package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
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

class TransactionSearchIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void searchesByNoteAndTagsIgnoringCaseAndAccentsWithAccurateTotals() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida Test", "EXPENSE", "#F97316", "utensils", null);
        Long salaryId = createCategory(userA.accessToken(), "Sueldo Test", "INCOME", "#10B981", "briefcase", null);

        TransactionResponse cafeWithAccent = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("12000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-10",
                "note", "Café con leche",
                "tags", List.of("mañana", "cafetería")));

        TransactionResponse cafePlain = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("8000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-11",
                "note", "cafe solo",
                "tags", List.of("tarde")));

        TransactionResponse tagMatchIncome = createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("50000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-12",
                "note", "Reembolso cliente",
                "tags", List.of("reunión", "reunión-cafe", "café-oficina")));

        TransactionResponse transferCafe = createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("20000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-04-13",
                "note", "Transferencia cafe"));

        TransactionResponse unrelated = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("15000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-14",
                "note", "Pasaje bus",
                "tags", List.of("transporte")));

        // Buscar "cafe" sin tilde encuentra "Café con leche", "cafe solo", etiqueta "café-oficina" y transferencia
        // sin duplicar tagMatchIncome aunque coincidan varias de sus etiquetas, y excluyendo transferencia de totals
        PagedTransactionsResponse plainSearch = search(userA.accessToken(), "cafe", "").getBody();
        assertThat(plainSearch).isNotNull();
        assertThat(plainSearch.content()).extracting(TransactionResponse::id)
                .containsExactly(transferCafe.id(), tagMatchIncome.id(), cafePlain.id(), cafeWithAccent.id());
        assertThat(plainSearch.totalElements()).isEqualTo(4);
        assertThat(plainSearch.totals().income()).isEqualByComparingTo("50000.00");
        assertThat(plainSearch.totals().expense()).isEqualByComparingTo("20000.00");
        assertThat(plainSearch.totals().net()).isEqualByComparingTo("30000.00");

        // Buscar "Café" con tilde y mayúscula encuentra "cafe solo" y viceversa
        PagedTransactionsResponse accentedSearch = search(userA.accessToken(), "Café", "").getBody();
        assertThat(accentedSearch).isNotNull();
        assertThat(accentedSearch.content()).extracting(TransactionResponse::id)
                .containsExactly(transferCafe.id(), tagMatchIncome.id(), cafePlain.id(), cafeWithAccent.id());

        // Búsqueda por etiqueta ignorando tildes y mayúsculas ("REUNION" -> etiqueta "reunión")
        PagedTransactionsResponse tagSearch = search(userA.accessToken(), "REUNION", "").getBody();
        assertThat(tagSearch).isNotNull();
        assertThat(tagSearch.content()).extracting(TransactionResponse::id)
                .containsExactly(tagMatchIncome.id());
        assertThat(tagSearch.totals().income()).isEqualByComparingTo("50000.00");
        assertThat(tagSearch.totals().expense()).isEqualByComparingTo("0.00");
        assertThat(tagSearch.totals().net()).isEqualByComparingTo("50000.00");
        assertThat(tagSearch.content()).extracting(TransactionResponse::id)
                .doesNotContain(unrelated.id());
    }

    @Test
    void searchesMultipleWordsWithAndAcrossNoteAndTagsAndTreatsBlankAsUnfiltered() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida Test", "EXPENSE", "#F97316", "utensils", null);

        TransactionResponse lunchWork = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("25000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-10",
                "note", "Almuerzo cliente",
                "tags", List.of("trabajo", "centro")));

        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("18000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-11",
                "note", "Almuerzo familia",
                "tags", List.of("domingo")));

        // Varias palabras en distinto orden cruzando etiqueta + nota
        PagedTransactionsResponse order1 = search(userA.accessToken(), "trabajo almuerzo", "").getBody();
        assertThat(order1).isNotNull();
        assertThat(order1.content()).extracting(TransactionResponse::id)
                .containsExactly(lunchWork.id());

        PagedTransactionsResponse order2 = search(userA.accessToken(), "cliente centro", "").getBody();
        assertThat(order2).isNotNull();
        assertThat(order2.content()).extracting(TransactionResponse::id)
                .containsExactly(lunchWork.id());

        PagedTransactionsResponse noMatch = search(userA.accessToken(), "trabajo cena", "").getBody();
        assertThat(noMatch).isNotNull();
        assertThat(noMatch.content()).isEmpty();
        assertThat(noMatch.totals().expense()).isEqualByComparingTo("0.00");

        // Vacía o solo espacios equivale a no buscar
        PagedTransactionsResponse blankSearch = search(userA.accessToken(), "   ", "").getBody();
        assertThat(blankSearch).isNotNull();
        assertThat(blankSearch.totalElements()).isEqualTo(2);

        PagedTransactionsResponse emptySearch = search(userA.accessToken(), "", "").getBody();
        assertThat(emptySearch).isNotNull();
        assertThat(emptySearch.totalElements()).isEqualTo(2);
    }

    @Test
    void escapesLikeWildcardsAndSpecialCharactersAndRejectsOver100Characters() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long foodId = createCategory(userA.accessToken(), "Comida Test", "EXPENSE", "#F97316", "utensils", null);

        TransactionResponse percentTx = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-01",
                "note", "Descuento 50%"));

        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-02",
                "note", "Pago 500"));

        TransactionResponse underscoreTx = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-03",
                "note", "cod_promo"));

        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-04",
                "note", "codXpromo"));

        TransactionResponse quotesAndBackslashTx = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-05",
                "note", "Café 'especial' \"VIP\" \\ !nota"));

        PagedTransactionsResponse percentResult = search(userA.accessToken(), "50%", "").getBody();
        assertThat(percentResult).isNotNull();
        assertThat(percentResult.content()).extracting(TransactionResponse::id)
                .containsExactly(percentTx.id());

        PagedTransactionsResponse underscoreResult = search(userA.accessToken(), "cod_promo", "").getBody();
        assertThat(underscoreResult).isNotNull();
        assertThat(underscoreResult.content()).extracting(TransactionResponse::id)
                .containsExactly(underscoreTx.id());

        PagedTransactionsResponse lonePercent = search(userA.accessToken(), "%", "").getBody();
        assertThat(lonePercent).isNotNull();
        assertThat(lonePercent.content()).extracting(TransactionResponse::id)
                .containsExactly(percentTx.id());

        PagedTransactionsResponse quotesResult = search(userA.accessToken(), "'especial' \"VIP\" \\ !nota", "").getBody();
        assertThat(quotesResult).isNotNull();
        assertThat(quotesResult.content()).extracting(TransactionResponse::id)
                .containsExactly(quotesAndBackslashTx.id());

        String tooLong = "a".repeat(101);
        ResponseEntity<ApiErrorResponse> invalidResponse = restTemplate.exchange(
                buildSearchUri(tooLong, ""),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(invalidResponse.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidResponse.getBody()).isNotNull();
        assertThat(invalidResponse.getBody().code()).isEqualTo("VALIDATION_ERROR");
        assertThat(invalidResponse.getBody().message()).contains("100 caracteres");
    }

    @Test
    void combinesSearchWithFiltersAndEnforcesTwoUserIsolation() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura123");

        Long cashA = createAccount(userA.accessToken(), "Efectivo Ana", "CASH", "500000.00");
        Long bankA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "900000.00");
        Long foodA = createCategory(userA.accessToken(), "Alimentación Ana", "EXPENSE", "#F97316", "utensils", null);
        Long restaurantsA = createCategory(userA.accessToken(), "Restaurantes Ana", "EXPENSE", "#EF4444", "utensils", foodA);
        Long salaryA = createCategory(userA.accessToken(), "Salario Ana", "INCOME", "#10B981", "briefcase", null);

        Long cashB = createAccount(userB.accessToken(), "Efectivo Luis", "CASH", "200000.00");
        Long foodB = createCategory(userB.accessToken(), "Comida Luis", "EXPENSE", "#F97316", "utensils", null);

        TransactionResponse target = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("35000.00"),
                "accountId", cashA,
                "categoryId", restaurantsA,
                "occurredOn", "2026-04-15",
                "note", "Cena aniversario",
                "tags", List.of("especial")));

        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("90000.00"),
                "accountId", bankA,
                "categoryId", restaurantsA,
                "occurredOn", "2026-04-15",
                "note", "Cena corporativa",
                "tags", List.of("especial")));

        createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("40000.00"),
                "accountId", cashA,
                "categoryId", salaryA,
                "occurredOn", "2026-04-15",
                "note", "Cena reembolso",
                "tags", List.of("especial")));

        createTransaction(userB.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("12000.00"),
                "accountId", cashB,
                "categoryId", foodB,
                "occurredOn", "2026-04-15",
                "note", "Otro gasto"));

        String extraFilters = "from=2026-04-01&to=2026-04-30&type=EXPENSE"
                + "&categoryIds=" + foodA
                + "&accountIds=" + cashA
                + "&minAmount=20000&maxAmount=50000";

        PagedTransactionsResponse combined = search(userA.accessToken(), "especial", extraFilters).getBody();
        assertThat(combined).isNotNull();
        assertThat(combined.content()).extracting(TransactionResponse::id)
                .containsExactly(target.id());
        assertThat(combined.totals().expense()).isEqualByComparingTo("35000.00");
        assertThat(combined.totals().income()).isEqualByComparingTo("0.00");

        // Usuario B no encuentra notas ni etiquetas del Usuario A
        PagedTransactionsResponse foreignNoteSearch = search(userB.accessToken(), "aniversario", "").getBody();
        assertThat(foreignNoteSearch).isNotNull();
        assertThat(foreignNoteSearch.content()).isEmpty();
        assertThat(foreignNoteSearch.totalElements()).isZero();
        assertThat(foreignNoteSearch.totals().net()).isEqualByComparingTo("0.00");

        PagedTransactionsResponse foreignTagSearch = search(userB.accessToken(), "especial", "").getBody();
        assertThat(foreignTagSearch).isNotNull();
        assertThat(foreignTagSearch.content()).isEmpty();
        assertThat(foreignTagSearch.totalElements()).isZero();
        assertThat(foreignTagSearch.totals().net()).isEqualByComparingTo("0.00");
    }

    private ResponseEntity<PagedTransactionsResponse> search(String token, String q, String extraParams) {
        return restTemplate.exchange(
                buildSearchUri(q, extraParams),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                PagedTransactionsResponse.class);
    }

    private URI buildSearchUri(String q, String extraParams) {
        StringBuilder sb = new StringBuilder("/api/v1/transactions?page=0&size=20");
        if (extraParams != null && !extraParams.isBlank()) {
            sb.append('&').append(extraParams);
        }
        String encodedQ = URLEncoder.encode(q, StandardCharsets.UTF_8).replace("+", "%20");
        sb.append("&q=").append(encodedQ);
        return URI.create(sb.toString());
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
