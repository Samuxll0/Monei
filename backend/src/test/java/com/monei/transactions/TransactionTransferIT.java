package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.AccountMovementTotals;
import com.monei.accounts.AccountMovementTotalsProvider;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

class TransactionTransferIT extends AbstractTwoUserIntegrationTest {

    @Autowired
    private AccountMovementTotalsProvider movementTotalsProvider;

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
    void transfersBetweenActiveAccountsAdjustsBothBalancesPreservesTotalAndExcludesFromExpenseIncomeTotals() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long bancoId = createAccount(userA.accessToken(), "Banco", "BANK", "200000.00");
        Long efectivoId = createAccount(userA.accessToken(), "Efectivo", "CASH", "50000.00");

        LocalDate todayBogota = LocalDate.now(ZoneId.of("America/Bogota"));

        ResponseEntity<TransactionResponse> createResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("75000.25"),
                        "accountId", bancoId,
                        "toAccountId", efectivoId,
                        "note", "  Retiro cajero  ",
                        "tags", List.of("  #Retiro ", "efectivo")),
                TransactionResponse.class);

        assertThat(createResp.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        TransactionResponse transfer = createResp.getBody();
        assertThat(transfer).isNotNull();
        assertThat(transfer.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(transfer.source()).isEqualTo(TransactionSource.APP);
        assertThat(transfer.currency()).isEqualTo(Currency.COP);
        assertThat(transfer.categoryId()).isNull();
        assertThat(transfer.categoryName()).isNull();
        assertThat(transfer.occurredOn()).isEqualTo(todayBogota);
        assertThat(transfer.accountId()).isEqualTo(bancoId);
        assertThat(transfer.accountName()).isEqualTo("Banco");
        assertThat(transfer.accountBalance()).isEqualByComparingTo("124999.75");
        assertThat(transfer.toAccountId()).isEqualTo(efectivoId);
        assertThat(transfer.toAccountName()).isEqualTo("Efectivo");
        assertThat(transfer.toAccountBalance()).isEqualByComparingTo("125000.25");
        assertThat(transfer.note()).isEqualTo("Retiro cajero");
        assertThat(transfer.tags()).extracting(TagResponse::name).containsExactly("efectivo", "retiro");

        AccountsListResponse accounts = getAccounts(userA.accessToken());
        assertThat(accounts.summary().totalBalance()).isEqualByComparingTo("250000.00");
        assertThat(accounts.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(bancoId);
            assertThat(account.balance()).isEqualByComparingTo("124999.75");
            assertThat(account.hasTransactions()).isTrue();
        });
        assertThat(accounts.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(efectivoId);
            assertThat(account.balance()).isEqualByComparingTo("125000.25");
            assertThat(account.hasTransactions()).isTrue();
        });

        Map<Long, AccountMovementTotals> totals = movementTotalsProvider.findTotalsByUserId(userA.userId());
        AccountMovementTotals bancoTotals = totals.get(bancoId);
        AccountMovementTotals efectivoTotals = totals.get(efectivoId);
        assertThat(bancoTotals).isNotNull();
        assertThat(efectivoTotals).isNotNull();
        assertThat(bancoTotals.income()).isEqualByComparingTo("0.00");
        assertThat(bancoTotals.expense()).isEqualByComparingTo("0.00");
        assertThat(bancoTotals.outgoingTransfers()).isEqualByComparingTo("75000.25");
        assertThat(efectivoTotals.income()).isEqualByComparingTo("0.00");
        assertThat(efectivoTotals.expense()).isEqualByComparingTo("0.00");
        assertThat(efectivoTotals.incomingTransfers()).isEqualByComparingTo("75000.25");

        PagedTransactionsResponse page = getTransactions(userA.accessToken(), 0, 20).getBody();
        assertThat(page).isNotNull();
        assertThat(page.totalElements()).isEqualTo(1);
        TransactionResponse listed = page.content().getFirst();
        assertThat(listed.id()).isEqualTo(transfer.id());
        assertThat(listed.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(listed.accountName()).isEqualTo("Banco");
        assertThat(listed.toAccountName()).isEqualTo("Efectivo");
        assertThat(listed.categoryId()).isNull();
    }

    @Test
    void rejectsSameAccountArchivedAccountDifferentCurrencyCategoryAndBadAmounts() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long active1 = createAccount(userA.accessToken(), "Banco", "BANK", "100000.00");
        Long active2 = createAccount(userA.accessToken(), "Efectivo", "CASH", "50000.00");
        Long toArchive = createAccount(userA.accessToken(), "Billetera Vieja", "DIGITAL_WALLET", "10000.00");
        Long usdAccount = createAccount(userA.accessToken(), "Cuenta USD", "BANK", "500.00");
        jdbcTemplate.update("UPDATE accounts SET currency = 'USD' WHERE id = ?", usdAccount);
        Long expenseCategoryId = createCategory(userA.accessToken(), "EXPENSE");

        ResponseEntity<ApiErrorResponse> sameAccountResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("5000.00"),
                        "accountId", active1,
                        "toAccountId", active1),
                ApiErrorResponse.class);
        assertThat(sameAccountResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(sameAccountResp.getBody()).isNotNull();
        assertThat(sameAccountResp.getBody().code()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<TransactionResponse> seedExpense = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("1000.00"),
                        "accountId", toArchive,
                        "categoryId", expenseCategoryId,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(seedExpense.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + toArchive,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<ApiErrorResponse> archivedOriginResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("2000.00"),
                        "accountId", toArchive,
                        "toAccountId", active1),
                ApiErrorResponse.class);
        assertThat(archivedOriginResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(archivedOriginResp.getBody()).isNotNull();
        assertThat(archivedOriginResp.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");

        ResponseEntity<ApiErrorResponse> archivedDestResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("2000.00"),
                        "accountId", active1,
                        "toAccountId", toArchive),
                ApiErrorResponse.class);
        assertThat(archivedDestResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(archivedDestResp.getBody()).isNotNull();
        assertThat(archivedDestResp.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");

        ResponseEntity<ApiErrorResponse> diffCurrencyResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", active1,
                        "toAccountId", usdAccount),
                ApiErrorResponse.class);
        assertThat(diffCurrencyResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(diffCurrencyResp.getBody()).isNotNull();
        assertThat(diffCurrencyResp.getBody().code()).isEqualTo("CURRENCY_MISMATCH");

        ResponseEntity<ApiErrorResponse> withCategoryResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", active1,
                        "toAccountId", active2,
                        "categoryId", expenseCategoryId),
                ApiErrorResponse.class);
        assertThat(withCategoryResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(withCategoryResp.getBody()).isNotNull();
        assertThat(withCategoryResp.getBody().code()).isEqualTo("VALIDATION_ERROR");

        for (BigDecimal badAmount : List.of(BigDecimal.ZERO, new BigDecimal("-10.00"), new BigDecimal("1.234"))) {
            ResponseEntity<ApiErrorResponse> amountResp = postTransaction(
                    userA.accessToken(),
                    Map.of(
                            "type", "TRANSFER",
                            "amount", badAmount,
                            "accountId", active1,
                            "toAccountId", active2),
                    ApiErrorResponse.class);
            assertThat(amountResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(amountResp.getBody()).isNotNull();
            assertThat(amountResp.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }

        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<ApiErrorResponse> unauthResp = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "type", "TRANSFER",
                                "amount", new BigDecimal("5000.00"),
                                "accountId", active1,
                                "toAccountId", active2),
                        jsonHeaders),
                ApiErrorResponse.class);
        assertThat(unauthResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void enforcesTwoUserIsolationWith404ForOriginAndDestination() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA1 = createAccount(userA.accessToken(), "Banco Ana", "BANK", "80000.00");
        Long accountA2 = createAccount(userA.accessToken(), "Efectivo Ana", "CASH", "20000.00");
        Long accountB = createAccount(userB.accessToken(), "Banco Luis", "BANK", "90000.00");

        ResponseEntity<ApiErrorResponse> foreignOriginResp = postTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", accountA1,
                        "toAccountId", accountB),
                ApiErrorResponse.class);
        assertThat(foreignOriginResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignOriginResp.getBody()).isNotNull();
        assertThat(foreignOriginResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> foreignDestResp = postTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", accountB,
                        "toAccountId", accountA1),
                ApiErrorResponse.class);
        assertThat(foreignDestResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignDestResp.getBody()).isNotNull();
        assertThat(foreignDestResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<TransactionResponse> validTransferA = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", accountA1,
                        "toAccountId", accountA2),
                TransactionResponse.class);
        assertThat(validTransferA.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        PagedTransactionsResponse listB = getTransactions(userB.accessToken(), 0, 20).getBody();
        assertThat(listB).isNotNull();
        assertThat(listB.totalElements()).isZero();
        assertThat(listB.content()).isEmpty();

        AccountWithBalanceResponse bankB = getAccounts(userB.accessToken()).accounts().getFirst();
        assertThat(bankB.balance()).isEqualByComparingTo("90000.00");
        assertThat(getAccounts(userA.accessToken()).summary().totalBalance()).isEqualByComparingTo("100000.00");
    }

    @Test
    void rollsBackTransferCompletelyWhenTagAttachmentFails() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long originId = createAccount(userA.accessToken(), "Banco", "BANK", "100000.00");
        Long destId = createAccount(userA.accessToken(), "Efectivo", "CASH", "30000.00");

        ResponseEntity<ApiErrorResponse> tooManyTagsResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("20000.00"),
                        "accountId", originId,
                        "toAccountId", destId,
                        "tags", List.of("t1", "t2", "t3", "t4", "t5", "t6", "t7", "t8", "t9", "t10", "t11")),
                ApiErrorResponse.class);
        assertThat(tooManyTagsResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        doThrow(new RuntimeException("Fallo simulado al asociar etiquetas"))
                .when(tagService)
                .attachTagsToTransaction(eq(userA.userId()), any(), eq(List.of("forzar-rollback-transfer")));

        ResponseEntity<ApiErrorResponse> spyFailureResp = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("25000.00"),
                        "accountId", originId,
                        "toAccountId", destId,
                        "tags", List.of("forzar-rollback-transfer")),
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

        AccountsListResponse accountsAfter = getAccounts(userA.accessToken());
        assertThat(accountsAfter.summary().totalBalance()).isEqualByComparingTo("130000.00");
        assertThat(accountsAfter.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(originId);
            assertThat(account.balance()).isEqualByComparingTo("100000.00");
            assertThat(account.hasTransactions()).isFalse();
        });
        assertThat(accountsAfter.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(destId);
            assertThat(account.balance()).isEqualByComparingTo("30000.00");
            assertThat(account.hasTransactions()).isFalse();
        });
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
        ResponseEntity<CategoryResponse> response = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "name", "Comida",
                                "type", type,
                                "color", "#F97316",
                                "icon", "utensils"),
                        headers),
                CategoryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }
}
