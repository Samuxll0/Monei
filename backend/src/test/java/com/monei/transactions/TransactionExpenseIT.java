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

class TransactionExpenseIT extends AbstractTwoUserIntegrationTest {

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
    void createsExpenseUpdatesAccountBalanceAttachesTagsAndListsPaginatedNewestFirst() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        Long expenseCategoryId = createCategory(userA.accessToken(), "EXPENSE");

        ResponseEntity<TransactionResponse> firstCreate = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("15000.50"),
                        "accountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01",
                        "note", "  Almuerzo corrientazo  ",
                        "tags", List.of("  #Almuerzo  ", "trabajo", "almuerzo")),
                TransactionResponse.class);

        assertThat(firstCreate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TransactionResponse first = firstCreate.getBody();
        assertThat(first).isNotNull();
        assertThat(first.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(first.source()).isEqualTo(TransactionSource.APP);
        assertThat(first.currency()).isEqualTo(Currency.COP);
        assertThat(first.amount()).isEqualByComparingTo("15000.50");
        assertThat(first.accountBalance()).isEqualByComparingTo("84999.50");
        assertThat(first.accountId()).isEqualTo(accountId);
        assertThat(first.accountName()).isEqualTo("Efectivo");
        assertThat(first.categoryId()).isEqualTo(expenseCategoryId);
        assertThat(first.note()).isEqualTo("Almuerzo corrientazo");
        assertThat(first.occurredOn()).isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(first.tags()).extracting(TagResponse::name).containsExactly("almuerzo", "trabajo");

        AccountsListResponse accountsAfterFirst = getAccounts(userA.accessToken());
        AccountWithBalanceResponse efectivo = accountsAfterFirst.accounts().getFirst();
        assertThat(efectivo.balance()).isEqualByComparingTo("84999.50");
        assertThat(efectivo.hasTransactions()).isTrue();
        assertThat(accountsAfterFirst.summary().totalBalance()).isEqualByComparingTo("84999.50");

        ResponseEntity<TransactionResponse> secondCreate = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("5000"),
                        "accountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-02"),
                TransactionResponse.class);
        assertThat(secondCreate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(secondCreate.getBody()).isNotNull();
        assertThat(secondCreate.getBody().accountBalance()).isEqualByComparingTo("79999.50");
        assertThat(secondCreate.getBody().tags()).isEmpty();
        assertThat(secondCreate.getBody().note()).isNull();

        ResponseEntity<TransactionResponse> overdraftCreate = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("100000.00"),
                        "accountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-03"),
                TransactionResponse.class);
        assertThat(overdraftCreate.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(overdraftCreate.getBody()).isNotNull();
        assertThat(overdraftCreate.getBody().accountBalance()).isEqualByComparingTo("-20000.50");

        ResponseEntity<PagedTransactionsResponse> page0Response =
                getTransactions(userA.accessToken(), 0, 1);
        assertThat(page0Response.getStatusCode()).isEqualTo(HttpStatus.OK);
        PagedTransactionsResponse page0 = page0Response.getBody();
        assertThat(page0).isNotNull();
        assertThat(page0.page()).isZero();
        assertThat(page0.size()).isEqualTo(1);
        assertThat(page0.totalElements()).isEqualTo(3);
        assertThat(page0.hasNext()).isTrue();
        assertThat(page0.content()).singleElement().satisfies(tx -> {
            assertThat(tx.id()).isEqualTo(overdraftCreate.getBody().id());
            assertThat(tx.amount()).isEqualByComparingTo("100000.00");
        });

        ResponseEntity<PagedTransactionsResponse> page2Response =
                getTransactions(userA.accessToken(), 2, 1);
        PagedTransactionsResponse page2 = page2Response.getBody();
        assertThat(page2).isNotNull();
        assertThat(page2.hasNext()).isFalse();
        assertThat(page2.content()).singleElement().satisfies(tx -> {
            assertThat(tx.id()).isEqualTo(first.id());
            assertThat(tx.tags()).extracting(TagResponse::name).containsExactly("almuerzo", "trabajo");
        });
    }

    @Test
    void rejectsNonExpenseInvalidAmountsDatesNotesAndUnauthenticatedAccess() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "50000.00");
        Long expenseCategoryId = createCategory(userA.accessToken(), "EXPENSE");

        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()),
                ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ResponseEntity<ApiErrorResponse> expenseWithToAccountResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("1000.00"),
                        "accountId", accountId,
                        "toAccountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(expenseWithToAccountResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(expenseWithToAccountResp.getBody()).isNotNull();
        assertThat(expenseWithToAccountResp.getBody().code()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<ApiErrorResponse> missingTypeResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "amount", new BigDecimal("1000.00"),
                        "accountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(missingTypeResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(missingTypeResp.getBody()).isNotNull();
        assertThat(missingTypeResp.getBody().code()).isEqualTo("VALIDATION_ERROR");

        for (BigDecimal badAmount : List.of(BigDecimal.ZERO, new BigDecimal("-50.00"), new BigDecimal("12.345"))) {
            ResponseEntity<ApiErrorResponse> amountResp = postTransaction(
                    userA.accessToken(),
                    Map.of(
                            "type", "EXPENSE",
                            "amount", badAmount,
                            "accountId", accountId,
                            "categoryId", expenseCategoryId,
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
                            "type", "EXPENSE",
                            "amount", new BigDecimal("1000.00"),
                            "accountId", accountId,
                            "categoryId", expenseCategoryId,
                            "occurredOn", badDate.toString()),
                    ApiErrorResponse.class);
            assertThat(dateResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(dateResp.getBody()).isNotNull();
            assertThat(dateResp.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }

        ResponseEntity<ApiErrorResponse> longNoteResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("1000.00"),
                        "accountId", accountId,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01",
                        "note", "a".repeat(256)),
                ApiErrorResponse.class);
        assertThat(longNoteResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(longNoteResp.getBody()).isNotNull();
        assertThat(longNoteResp.getBody().code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void rejectsArchivedAccountAndIncomeCategory() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long account1 = createAccount(userA.accessToken(), "Efectivo", "CASH", "50000.00");
        Long account2 = createAccount(userA.accessToken(), "Billetera Vieja", "DIGITAL_WALLET", "10000.00");
        Long expenseCategoryId = createCategory(userA.accessToken(), "EXPENSE");
        Long incomeCategoryId = createCategory(userA.accessToken(), "INCOME");

        ResponseEntity<TransactionResponse> seedExpense = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("1000.00"),
                        "accountId", account2,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(seedExpense.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + account2,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<ApiErrorResponse> archivedResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("2000.00"),
                        "accountId", account2,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(archivedResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(archivedResp.getBody()).isNotNull();
        assertThat(archivedResp.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");

        ResponseEntity<ApiErrorResponse> wrongCategoryResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("2000.00"),
                        "accountId", account1,
                        "categoryId", incomeCategoryId,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(wrongCategoryResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrongCategoryResp.getBody()).isNotNull();
        assertThat(wrongCategoryResp.getBody().code()).isEqualTo("CATEGORY_TYPE_MISMATCH");
    }

    @Test
    void enforcesStrictTwoUserIsolationWith404AndSeparateLists() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA = createAccount(userA.accessToken(), "Efectivo Ana", "CASH", "80000.00");
        Long categoryA = createCategory(userA.accessToken(), "EXPENSE");
        Long accountB = createAccount(userB.accessToken(), "Banco Luis", "BANK", "90000.00");
        Long categoryB = createCategory(userB.accessToken(), "EXPENSE");

        ResponseEntity<ApiErrorResponse> foreignAccountResp = postTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", accountA,
                        "categoryId", categoryB,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(foreignAccountResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignAccountResp.getBody()).isNotNull();
        assertThat(foreignAccountResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> foreignCategoryResp = postTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", accountB,
                        "categoryId", categoryA,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(foreignCategoryResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignCategoryResp.getBody()).isNotNull();
        assertThat(foreignCategoryResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<TransactionResponse> validA = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("5000.00"),
                        "accountId", accountA,
                        "categoryId", categoryA,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(validA.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        PagedTransactionsResponse listB = getTransactions(userB.accessToken(), 0, 20).getBody();
        assertThat(listB).isNotNull();
        assertThat(listB.totalElements()).isZero();
        assertThat(listB.content()).isEmpty();
    }

    @Test
    void rollsBackTransactionAndBalanceWhenTagAttachmentFails() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "60000.00");
        Long categoryId = createCategory(userA.accessToken(), "EXPENSE");

        ResponseEntity<ApiErrorResponse> tooManyTagsResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("12000.00"),
                        "accountId", accountId,
                        "categoryId", categoryId,
                        "occurredOn", "2026-04-01",
                        "tags", List.of("t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8", "t9", "t10", "t11")),
                ApiErrorResponse.class);
        assertThat(tooManyTagsResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        doThrow(new RuntimeException("Fallo simulado al asociar etiquetas"))
                .when(tagService)
                .attachTagsToTransaction(eq(userA.userId()), any(), eq(List.of("forzar-rollback")));

        ResponseEntity<ApiErrorResponse> spyFailureResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", accountId,
                        "categoryId", categoryId,
                        "occurredOn", "2026-04-01",
                        "tags", List.of("forzar-rollback")),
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
