package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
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

class TransactionFilterIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void filtersByInclusiveDateRangeTypeAccountAndAmountRangeWithAccurateTotals() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");
        Long archivedWalletId = createAccount(userA.accessToken(), "Billetera", "DIGITAL_WALLET", "200000.00");

        Long foodId = createCategory(userA.accessToken(), "Comida Test", "EXPENSE", "#F97316", "utensils", null);
        Long salaryId = createCategory(userA.accessToken(), "Sueldo Test", "INCOME", "#10B981", "briefcase", null);

        TransactionResponse beforeRange = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("15000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-03-31",
                "note", "Fuera antes"));

        TransactionResponse startEdge = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-04-01",
                "note", "Borde inicial"));

        TransactionResponse midIncome = createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("80000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-15",
                "note", "Bono abril"));

        TransactionResponse midTransfer = createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("50000.00"),
                "accountId", bankId,
                "toAccountId", archivedWalletId,
                "occurredOn", "2026-04-20",
                "note", "Transferencia hacia billetera"));

        TransactionResponse endEdge = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("50000.00"),
                "accountId", archivedWalletId,
                "categoryId", foodId,
                "occurredOn", "2026-04-30",
                "note", "Borde final archivada"));

        TransactionResponse afterRange = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("25000.00"),
                "accountId", cashId,
                "categoryId", foodId,
                "occurredOn", "2026-05-01",
                "note", "Fuera después"));

        // Archivar billetera para comprobar que accountIds sigue encontrando sus movimientos
        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + archivedWalletId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        // 1. Rango de fechas inclusivo en ambos extremos (totals excluye midTransfer)
        PagedTransactionsResponse dateRange = getFiltered(
                userA.accessToken(), "page=0&size=20&from=2026-04-01&to=2026-04-30").getBody();
        assertThat(dateRange).isNotNull();
        assertThat(dateRange.content()).extracting(TransactionResponse::id)
                .containsExactly(endEdge.id(), midTransfer.id(), midIncome.id(), startEdge.id());
        assertThat(dateRange.totals().income()).isEqualByComparingTo("80000.00");
        assertThat(dateRange.totals().expense()).isEqualByComparingTo("60000.00");
        assertThat(dateRange.totals().net()).isEqualByComparingTo("20000.00");

        // 2. Solo from y solo to
        PagedTransactionsResponse onlyFrom = getFiltered(
                userA.accessToken(), "page=0&size=20&from=2026-04-30").getBody();
        assertThat(onlyFrom).isNotNull();
        assertThat(onlyFrom.content()).extracting(TransactionResponse::id)
                .containsExactly(afterRange.id(), endEdge.id());

        PagedTransactionsResponse onlyTo = getFiltered(
                userA.accessToken(), "page=0&size=20&to=2026-04-01").getBody();
        assertThat(onlyTo).isNotNull();
        assertThat(onlyTo.content()).extracting(TransactionResponse::id)
                .containsExactly(startEdge.id(), beforeRange.id());

        // 3. Filtro por type (EXPENSE, INCOME, TRANSFER)
        PagedTransactionsResponse onlyTransfer = getFiltered(
                userA.accessToken(), "page=0&size=20&type=TRANSFER").getBody();
        assertThat(onlyTransfer).isNotNull();
        assertThat(onlyTransfer.content()).extracting(TransactionResponse::id)
                .containsExactly(midTransfer.id());
        assertThat(onlyTransfer.totals().income()).isEqualByComparingTo("0.00");
        assertThat(onlyTransfer.totals().expense()).isEqualByComparingTo("0.00");
        assertThat(onlyTransfer.totals().net()).isEqualByComparingTo("0.00");

        PagedTransactionsResponse onlyIncome = getFiltered(
                userA.accessToken(), "page=0&size=20&type=INCOME").getBody();
        assertThat(onlyIncome).isNotNull();
        assertThat(onlyIncome.content()).extracting(TransactionResponse::id)
                .containsExactly(midIncome.id());
        assertThat(onlyIncome.totals().income()).isEqualByComparingTo("80000.00");
        assertThat(onlyIncome.totals().expense()).isEqualByComparingTo("0.00");
        assertThat(onlyIncome.totals().net()).isEqualByComparingTo("80000.00");

        // 4. accountIds: una cuenta (incluyendo como destino de transferencia y archivada) y varias con OR
        PagedTransactionsResponse walletAccount = getFiltered(
                userA.accessToken(), "page=0&size=20&accountIds=" + archivedWalletId).getBody();
        assertThat(walletAccount).isNotNull();
        assertThat(walletAccount.content()).extracting(TransactionResponse::id)
                .containsExactly(endEdge.id(), midTransfer.id());
        assertThat(walletAccount.totals().income()).isEqualByComparingTo("0.00");
        assertThat(walletAccount.totals().expense()).isEqualByComparingTo("50000.00");
        assertThat(walletAccount.totals().net()).isEqualByComparingTo("-50000.00");

        PagedTransactionsResponse multiAccounts = getFiltered(
                userA.accessToken(), "page=0&size=20&accountIds=" + cashId + "," + bankId).getBody();
        assertThat(multiAccounts).isNotNull();
        assertThat(multiAccounts.totalElements()).isEqualTo(5);

        // 5. Rango de monto inclusivo (10000 a 50000)
        PagedTransactionsResponse amountRange = getFiltered(
                userA.accessToken(), "page=0&size=20&minAmount=10000&maxAmount=50000").getBody();
        assertThat(amountRange).isNotNull();
        assertThat(amountRange.content()).extracting(TransactionResponse::id)
                .containsExactly(afterRange.id(), endEdge.id(), midTransfer.id(), startEdge.id(), beforeRange.id());

        PagedTransactionsResponse onlyMinAmount = getFiltered(
                userA.accessToken(), "page=0&size=20&minAmount=60000").getBody();
        assertThat(onlyMinAmount).isNotNull();
        assertThat(onlyMinAmount.content()).extracting(TransactionResponse::id)
                .containsExactly(midIncome.id());

        PagedTransactionsResponse onlyMaxAmount = getFiltered(
                userA.accessToken(), "page=0&size=20&maxAmount=15000").getBody();
        assertThat(onlyMaxAmount).isNotNull();
        assertThat(onlyMaxAmount.content()).extracting(TransactionResponse::id)
                .containsExactly(startEdge.id(), beforeRange.id());
    }

    @Test
    void expandsParentCategoriesToSubcategoriesCombinesFiltersAndCalculatesGlobalTotalsAcrossPages() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");

        Long foodParentId = createCategory(userA.accessToken(), "Comida Hogar", "EXPENSE", "#F97316", "utensils", null);
        Long restaurantsChildId = createCategory(userA.accessToken(), "Restaurantes", "EXPENSE", "#EF4444", "utensils", foodParentId);
        Long marketChildId = createCategory(userA.accessToken(), "Supermercado", "EXPENSE", "#D97706", "shopping-bag", foodParentId);
        Long transportId = createCategory(userA.accessToken(), "Movilidad", "EXPENSE", "#3B82F6", "car", null);
        Long salaryId = createCategory(userA.accessToken(), "Sueldo", "INCOME", "#10B981", "briefcase", null);

        TransactionResponse txParent = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("12000.50"),
                "accountId", cashId,
                "categoryId", foodParentId,
                "occurredOn", "2026-04-02",
                "note", "Snacks"));

        TransactionResponse txChild1 = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("35000.25"),
                "accountId", cashId,
                "categoryId", restaurantsChildId,
                "occurredOn", "2026-04-03",
                "note", "Almuerzo"));

        TransactionResponse txChild2 = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("85000.00"),
                "accountId", bankId,
                "categoryId", marketChildId,
                "occurredOn", "2026-04-04",
                "note", "Mercado semanal"));

        TransactionResponse txTransport = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("9500.00"),
                "accountId", cashId,
                "categoryId", transportId,
                "occurredOn", "2026-04-05",
                "note", "Bus"));

        TransactionResponse txSalary = createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("200000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-06",
                "note", "Quincena"));

        createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("50000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-04-07",
                "note", "Traslado"));

        // Categoría padre incluye padre + subcategorías y excluye transporte/transferencia
        PagedTransactionsResponse byParent = getFiltered(
                userA.accessToken(), "page=0&size=20&categoryIds=" + foodParentId).getBody();
        assertThat(byParent).isNotNull();
        assertThat(byParent.content()).extracting(TransactionResponse::id)
                .containsExactly(txChild2.id(), txChild1.id(), txParent.id());
        assertThat(byParent.totals().expense()).isEqualByComparingTo("132000.75");
        assertThat(byParent.totals().income()).isEqualByComparingTo("0.00");
        assertThat(byParent.totals().net()).isEqualByComparingTo("-132000.75");

        // Subcategoría específica solo trae esa subcategoría
        PagedTransactionsResponse byChild = getFiltered(
                userA.accessToken(), "page=0&size=20&categoryIds=" + restaurantsChildId).getBody();
        assertThat(byChild).isNotNull();
        assertThat(byChild.content()).extracting(TransactionResponse::id)
                .containsExactly(txChild1.id());

        // Múltiples categorías (OR)
        PagedTransactionsResponse multiCat = getFiltered(
                userA.accessToken(), "page=0&size=20&categoryIds=" + restaurantsChildId + "," + transportId).getBody();
        assertThat(multiCat).isNotNull();
        assertThat(multiCat.content()).extracting(TransactionResponse::id)
                .containsExactly(txTransport.id(), txChild1.id());

        // Combinación AND + paginación size=1: totals debe sumar TODOS los filtrados, no solo la página actual
        PagedTransactionsResponse combinedPaged = getFiltered(
                userA.accessToken(),
                "page=0&size=1&from=2026-04-03&to=2026-04-07&accountIds=" + bankId + "&minAmount=50000").getBody();
        assertThat(combinedPaged).isNotNull();
        assertThat(combinedPaged.totalElements()).isEqualTo(3); // traslado, salary, child2
        assertThat(combinedPaged.hasNext()).isTrue();
        assertThat(combinedPaged.content()).hasSize(1);
        assertThat(combinedPaged.totals().income()).isEqualByComparingTo("200000.00");
        assertThat(combinedPaged.totals().expense()).isEqualByComparingTo("85000.00");
        assertThat(combinedPaged.totals().net()).isEqualByComparingTo("115000.00");
        assertThat(txSalary.id()).isNotNull();
    }

    @Test
    void rejectsInvalidRangesAndInvalidAmountsWith400ValidationError() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String query : new String[] {
            "from=2026-05-01&to=2026-04-01",
            "minAmount=50000&maxAmount=10000",
            "minAmount=-100",
            "maxAmount=1e5",
            "minAmount=10.123",
            "from=no-es-fecha",
            "type=UNKNOWN"
        }) {
            ResponseEntity<ApiErrorResponse> response = restTemplate.exchange(
                    "/api/v1/transactions?" + query,
                    HttpMethod.GET,
                    new HttpEntity<>(bearerHeaders(userA)),
                    ApiErrorResponse.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
            assertThat(response.getBody().message()).isNotBlank();
        }
    }

    @Test
    void preventsUserBFromFilteringOrInferringUserACategoriesAndAccounts() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "500000.00");
        Long parentCatA = createCategory(userA.accessToken(), "Comida Ana", "EXPENSE", "#F97316", "utensils", null);
        Long childCatA = createCategory(userA.accessToken(), "Café Ana", "EXPENSE", "#D97706", "coffee", parentCatA);
        createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("45000.00"),
                "accountId", accountA,
                "categoryId", childCatA,
                "occurredOn", "2026-04-10",
                "note", "Privado Ana"));

        Long accountB = createAccount(userB.accessToken(), "Efectivo Luis", "CASH", "100000.00");
        Long catB = createCategory(userB.accessToken(), "Transporte Luis", "EXPENSE", "#3B82F6", "car", null);
        createTransaction(userB.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("12000.00"),
                "accountId", accountB,
                "categoryId", catB,
                "occurredOn", "2026-04-10",
                "note", "Bus Luis"));

        PagedTransactionsResponse bWithForeignCategory = getFiltered(
                userB.accessToken(), "page=0&size=20&categoryIds=" + parentCatA).getBody();
        assertThat(bWithForeignCategory).isNotNull();
        assertThat(bWithForeignCategory.content()).isEmpty();
        assertThat(bWithForeignCategory.totalElements()).isZero();
        assertThat(bWithForeignCategory.totals().income()).isEqualByComparingTo("0.00");
        assertThat(bWithForeignCategory.totals().expense()).isEqualByComparingTo("0.00");
        assertThat(bWithForeignCategory.totals().net()).isEqualByComparingTo("0.00");

        PagedTransactionsResponse bWithForeignAccount = getFiltered(
                userB.accessToken(), "page=0&size=20&accountIds=" + accountA).getBody();
        assertThat(bWithForeignAccount).isNotNull();
        assertThat(bWithForeignAccount.content()).isEmpty();
        assertThat(bWithForeignAccount.totalElements()).isZero();
        assertThat(bWithForeignAccount.totals().net()).isEqualByComparingTo("0.00");
    }

    private ResponseEntity<PagedTransactionsResponse> getFiltered(String token, String query) {
        return restTemplate.exchange(
                "/api/v1/transactions?" + query,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                PagedTransactionsResponse.class);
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
