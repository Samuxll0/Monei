package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.Currency;
import com.monei.common.error.ApiErrorResponse;
import com.monei.tags.TagService;
import com.monei.tags.dto.TagResponse;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class TransactionIncomeIT extends AbstractTwoUserIntegrationTest {

    @MockitoSpyBean
    private TagService tagService;

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void createsIncomeIncreasesAccountBalanceAttachesTagsAndListsInTransactions() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Cuenta Banco", "BANK", "50000.00");
        Long expenseCategoryId = createCategory(userA.accessToken(), "EXPENSE");
        Long incomeCategoryId = createCategory(userA.accessToken(), "INCOME");

        ResponseEntity<TransactionResponse> expenseResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("80000.00"),
                        "accountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(expenseResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(expenseResp.getBody()).isNotNull();
        assertThat(expenseResp.getBody().accountBalance()).isEqualByComparingTo("-30000.00");

        ResponseEntity<TransactionResponse> incomeResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("150000.75"),
                        "accountId", accountId,
                        "categoryId", incomeCategoryId,
                        "occurredOn", "2026-04-02",
                        "note", "  Pago nómina  ",
                        "tags", List.of("  #Nómina ", "trabajo", "nomina")),
                TransactionResponse.class);

        assertThat(incomeResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TransactionResponse income = incomeResp.getBody();
        assertThat(income).isNotNull();
        assertThat(income.type()).isEqualTo(TransactionType.INCOME);
        assertThat(income.source()).isEqualTo(TransactionSource.APP);
        assertThat(income.currency()).isEqualTo(Currency.COP);
        assertThat(income.amount()).isEqualByComparingTo("150000.75");
        assertThat(income.accountBalance()).isEqualByComparingTo("120000.75");
        assertThat(income.accountId()).isEqualTo(accountId);
        assertThat(income.accountName()).isEqualTo("Cuenta Banco");
        assertThat(income.categoryId()).isEqualTo(incomeCategoryId);
        assertThat(income.categoryName()).isEqualTo("Salario");
        assertThat(income.note()).isEqualTo("Pago nómina");
        assertThat(income.occurredOn()).isEqualTo(LocalDate.of(2026, 4, 2));
        assertThat(income.tags()).extracting(TagResponse::name).containsExactly("nómina", "trabajo");

        AccountsListResponse accounts = getAccounts(userA.accessToken());
        AccountWithBalanceResponse bank = accounts.accounts().getFirst();
        assertThat(bank.balance()).isEqualByComparingTo("120000.75");
        assertThat(bank.hasTransactions()).isTrue();
        assertThat(accounts.summary().totalBalance()).isEqualByComparingTo("120000.75");

        PagedTransactionsResponse page = getTransactions(userA.accessToken(), 0, 20).getBody();
        assertThat(page).isNotNull();
        assertThat(page.totalElements()).isEqualTo(2);
        assertThat(page.content().getFirst().id()).isEqualTo(income.id());
        assertThat(page.content().getFirst().type()).isEqualTo(TransactionType.INCOME);
    }

    @Test
    void rejectsExpenseCategoryOnIncomeAndArchivedAccount() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long activeAccount = createAccount(userA.accessToken(), "Efectivo", "CASH", "40000.00");
        Long archivedAccount = createAccount(userA.accessToken(), "Billetera Vieja", "DIGITAL_WALLET", "10000.00");
        Long expenseCategoryId = createCategory(userA.accessToken(), "EXPENSE");
        Long incomeCategoryId = createCategory(userA.accessToken(), "INCOME");

        ResponseEntity<ApiErrorResponse> wrongCategoryResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("25000.00"),
                        "accountId", activeAccount,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-02"),
                ApiErrorResponse.class);
        assertThat(wrongCategoryResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrongCategoryResp.getBody()).isNotNull();
        assertThat(wrongCategoryResp.getBody().code()).isEqualTo("CATEGORY_TYPE_MISMATCH");

        ResponseEntity<TransactionResponse> seedMovement = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("5000.00"),
                        "accountId", archivedAccount,
                        "categoryId", incomeCategoryId,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(seedMovement.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + archivedAccount,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<ApiErrorResponse> archivedResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", archivedAccount,
                        "categoryId", incomeCategoryId,
                        "occurredOn", "2026-04-02"),
                ApiErrorResponse.class);
        assertThat(archivedResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(archivedResp.getBody()).isNotNull();
        assertThat(archivedResp.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");
    }

    @Test
    void rejectsInvalidAmountsDatesAndUnauthenticatedAccessForIncome() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "50000.00");
        Long incomeCategoryId = createCategory(userA.accessToken(), "INCOME");

        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "type", "INCOME",
                                "amount", new BigDecimal("1000.00"),
                                "accountId", accountId,
                                "categoryId", incomeCategoryId,
                                "occurredOn", "2026-04-01"),
                        jsonHeaders),
                ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        for (BigDecimal badAmount : List.of(BigDecimal.ZERO, new BigDecimal("-100.00"), new BigDecimal("12.345"))) {
            ResponseEntity<ApiErrorResponse> amountResp = postTransaction(
                    userA.accessToken(),
                    Map.of(
                            "type", "INCOME",
                            "amount", badAmount,
                            "accountId", accountId,
                            "categoryId", incomeCategoryId,
                            "occurredOn", "2026-04-01"),
                    ApiErrorResponse.class);
            assertThat(amountResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(amountResp.getBody()).isNotNull();
            assertThat(amountResp.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }

        LocalDate tooOld = LocalDate.of(1999, 12, 31);
        LocalDate tooFuture = LocalDate.now(ZoneId.of("America/Bogota")).plusYears(1).plusDays(1);
        for (LocalDate badDate : List.of(tooOld, tooFuture)) {
            ResponseEntity<ApiErrorResponse> dateResp = postTransaction(
                    userA.accessToken(),
                    Map.of(
                            "type", "INCOME",
                            "amount", new BigDecimal("1000.00"),
                            "accountId", accountId,
                            "categoryId", incomeCategoryId,
                            "occurredOn", badDate.toString()),
                    ApiErrorResponse.class);
            assertThat(dateResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(dateResp.getBody()).isNotNull();
            assertThat(dateResp.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }
    }

    @Test
    void enforcesTwoUserIsolationWith404ForIncome() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "80000.00");
        Long incomeCatA = createCategory(userA.accessToken(), "INCOME");
        Long accountB = createAccount(userB.accessToken(), "Banco Luis", "BANK", "90000.00");
        Long incomeCatB = createCategory(userB.accessToken(), "INCOME");

        ResponseEntity<ApiErrorResponse> foreignAccountResp = postTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", accountA,
                        "categoryId", incomeCatB,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(foreignAccountResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignAccountResp.getBody()).isNotNull();
        assertThat(foreignAccountResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> foreignCategoryResp = postTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", accountB,
                        "categoryId", incomeCatA,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(foreignCategoryResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignCategoryResp.getBody()).isNotNull();
        assertThat(foreignCategoryResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<TransactionResponse> validIncomeA = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("25000.00"),
                        "accountId", accountA,
                        "categoryId", incomeCatA,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(validIncomeA.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        PagedTransactionsResponse listB = getTransactions(userB.accessToken(), 0, 20).getBody();
        assertThat(listB).isNotNull();
        assertThat(listB.totalElements()).isZero();
        assertThat(listB.content()).isEmpty();

        AccountWithBalanceResponse accountAAfter = getAccounts(userA.accessToken()).accounts().getFirst();
        assertThat(accountAAfter.balance()).isEqualByComparingTo("105000.00");
    }

    @Test
    void rollsBackIncomeAndBalanceWhenTagAttachmentFails() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "60000.00");
        Long incomeCategoryId = createCategory(userA.accessToken(), "INCOME");

        ResponseEntity<ApiErrorResponse> tooManyTagsResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("12000.00"),
                        "accountId", accountId,
                        "categoryId", incomeCategoryId,
                        "occurredOn", "2026-04-01",
                        "tags", List.of("t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8", "t9", "t10", "t11")),
                ApiErrorResponse.class);
        assertThat(tooManyTagsResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        doThrow(new RuntimeException("Fallo simulado al asociar etiquetas"))
                .when(tagService)
                .attachTagsToTransaction(eq(userA.userId()), any(), eq(List.of("forzar-rollback-ingreso")));

        ResponseEntity<ApiErrorResponse> spyFailureResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", accountId,
                        "categoryId", incomeCategoryId,
                        "occurredOn", "2026-04-01",
                        "tags", List.of("forzar-rollback-ingreso")),
                ApiErrorResponse.class);
        assertThat(spyFailureResp.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        Integer txCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE user_id = ?", Integer.class, userA.userId());
        Integer tagLinkCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transaction_tags tt JOIN transactions t ON tt.transaction_id = t.id WHERE t.user_id = ?",
                Integer.class,
                userA.userId());
        assertThat(txCount).isZero();
        assertThat(tagLinkCount).isZero();

        AccountWithBalanceResponse accountAfter = getAccounts(userA.accessToken()).accounts().getFirst();
        assertThat(accountAfter.balance()).isEqualByComparingTo("60000.00");
        assertThat(accountAfter.hasTransactions()).isFalse();
    }

    private <T> ResponseEntity<T> postTransaction(String token, Map<String, Object> body, Class<T> responseType) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                responseType);
    }

    private ResponseEntity<PagedTransactionsResponse> getTransactions(String token, int page, int size) {
        return restTemplate.exchange(
                "/api/v1/transactions?page=" + page + "&size=" + size,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                PagedTransactionsResponse.class);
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

    private Long createCategory(String token, String type) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        boolean isIncome = "INCOME".equals(type);
        ResponseEntity<CategoryResponse> response = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "name", isIncome ? "Salario" : "Comida",
                                "type", type,
                                "color", isIncome ? "#10B981" : "#F97316",
                                "icon", isIncome ? "briefcase" : "utensils"),
                        headers),
                CategoryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }
}
