package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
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

class TransactionDeleteIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void deletesExpenseIncomeAndTransferRevertingExactBalancesAndRemovingTagLinks() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long bancoId = createAccount(userA.accessToken(), "Banco", "BANK", "200000.00");
        Long efectivoId = createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        Long comidaId = createCategory(userA.accessToken(), "Comida", "EXPENSE");
        Long salarioId = createCategory(userA.accessToken(), "Salario", "INCOME");

        TransactionResponse expense = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("25000.50"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01",
                        "tags", List.of("almuerzo", "trabajo")))
                .getBody();
        assertThat(expense).isNotNull();
        assertAccountBalance(userA.accessToken(), bancoId, "174999.50");
        assertThat(countTagLinksForTransaction(expense.id())).isEqualTo(2);

        ResponseEntity<Void> deleteExpenseResp = deleteTransaction(userA.accessToken(), expense.id(), Void.class);
        assertThat(deleteExpenseResp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertAccountBalance(userA.accessToken(), bancoId, "200000.00");
        assertTotalBalance(userA.accessToken(), "300000.00");
        assertThat(countTagLinksForTransaction(expense.id())).isZero();
        assertThat(countUserTags(userA.userId())).isEqualTo(2);

        ResponseEntity<ApiErrorResponse> getDeletedResp = restTemplate.exchange(
                "/api/v1/transactions/" + expense.id(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                ApiErrorResponse.class);
        assertThat(getDeletedResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        TransactionResponse income = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("60000.25"),
                        "accountId", bancoId,
                        "categoryId", salarioId,
                        "occurredOn", "2026-04-02"))
                .getBody();
        assertThat(income).isNotNull();
        assertAccountBalance(userA.accessToken(), bancoId, "260000.25");

        ResponseEntity<Void> deleteIncomeResp = deleteTransaction(userA.accessToken(), income.id(), Void.class);
        assertThat(deleteIncomeResp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertAccountBalance(userA.accessToken(), bancoId, "200000.00");
        assertTotalBalance(userA.accessToken(), "300000.00");

        TransactionResponse transfer = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("40000.75"),
                        "accountId", bancoId,
                        "toAccountId", efectivoId,
                        "occurredOn", "2026-04-03",
                        "tags", List.of("retiro")))
                .getBody();
        assertThat(transfer).isNotNull();
        assertAccountBalance(userA.accessToken(), bancoId, "159999.25");
        assertAccountBalance(userA.accessToken(), efectivoId, "140000.75");
        assertTotalBalance(userA.accessToken(), "300000.00");
        assertThat(countTagLinksForTransaction(transfer.id())).isEqualTo(1);

        ResponseEntity<Void> deleteTransferResp = deleteTransaction(userA.accessToken(), transfer.id(), Void.class);
        assertThat(deleteTransferResp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertAccountBalance(userA.accessToken(), bancoId, "200000.00");
        assertAccountBalance(userA.accessToken(), efectivoId, "100000.00");
        assertTotalBalance(userA.accessToken(), "300000.00");
        assertThat(countTagLinksForTransaction(transfer.id())).isZero();

        AccountsListResponse accounts = getAccounts(userA.accessToken());
        assertThat(accounts.accounts()).allSatisfy(account -> assertThat(account.hasTransactions()).isFalse());
    }

    @Test
    void returns404WhenDeletingTwiceOrNonExistentAnd401WhenUnauthenticated() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long bancoId = createAccount(userA.accessToken(), "Banco", "BANK", "50000.00");
        Long comidaId = createCategory(userA.accessToken(), "Comida", "EXPENSE");

        ResponseEntity<ApiErrorResponse> unauthResp = restTemplate.exchange(
                "/api/v1/transactions/1",
                HttpMethod.DELETE,
                new HttpEntity<>(new HttpHeaders()),
                ApiErrorResponse.class);
        assertThat(unauthResp.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        TransactionResponse created = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("5000.00"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01"))
                .getBody();
        assertThat(created).isNotNull();

        ResponseEntity<Void> firstDelete = deleteTransaction(userA.accessToken(), created.id(), Void.class);
        assertThat(firstDelete.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<ApiErrorResponse> secondDelete =
                deleteTransaction(userA.accessToken(), created.id(), ApiErrorResponse.class);
        assertThat(secondDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(secondDelete.getBody()).isNotNull();
        assertThat(secondDelete.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> missingDelete =
                deleteTransaction(userA.accessToken(), 999999L, ApiErrorResponse.class);
        assertThat(missingDelete.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingDelete.getBody()).isNotNull();
        assertThat(missingDelete.getBody().code()).isEqualTo("NOT_FOUND");
    }

    @Test
    void enforcesTwoUserIsolationWith404OnDelete() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "100000.00");
        Long comidaA = createCategory(userA.accessToken(), "Comida", "EXPENSE");

        TransactionResponse txA = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("30000.00"),
                        "accountId", accountA,
                        "categoryId", comidaA,
                        "occurredOn", "2026-04-01",
                        "tags", List.of("privado")))
                .getBody();
        assertThat(txA).isNotNull();

        ResponseEntity<ApiErrorResponse> foreignDeleteResp =
                deleteTransaction(userB.accessToken(), txA.id(), ApiErrorResponse.class);
        assertThat(foreignDeleteResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignDeleteResp.getBody()).isNotNull();
        assertThat(foreignDeleteResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<TransactionResponse> userAGetResp = restTemplate.exchange(
                "/api/v1/transactions/" + txA.id(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                TransactionResponse.class);
        assertThat(userAGetResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(countTagLinksForTransaction(txA.id())).isEqualTo(1);
        assertAccountBalance(userA.accessToken(), accountA, "70000.00");
    }

    private ResponseEntity<TransactionResponse> postTransaction(String token, Map<String, Object> body) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<TransactionResponse> response = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(body, headers),
                TransactionResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        return response;
    }

    private <T> ResponseEntity<T> deleteTransaction(String token, Long id, Class<T> responseType) {
        return restTemplate.exchange(
                "/api/v1/transactions/" + id,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(token)),
                responseType);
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
        AccountsListResponse response = restTemplate.exchange(
                "/api/v1/accounts",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                AccountsListResponse.class)
                .getBody();
        assertThat(response).isNotNull();
        return response;
    }

    private void assertAccountBalance(String token, Long accountId, String expected) {
        AccountsListResponse accounts = getAccounts(token);
        assertThat(accounts.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(accountId);
            assertThat(account.balance()).isEqualByComparingTo(expected);
        });
    }

    private void assertTotalBalance(String token, String expected) {
        assertThat(getAccounts(token).summary().totalBalance()).isEqualByComparingTo(expected);
    }

    private Long createCategory(String token, String name, String type) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        boolean isIncome = "INCOME".equals(type);
        ResponseEntity<CategoryResponse> response = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of(
                                "name", name,
                                "type", type,
                                "color", isIncome ? "#10B981" : "#F97316",
                                "icon", isIncome ? "briefcase" : "utensils"),
                        headers),
                CategoryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }

    private Integer countTagLinksForTransaction(Long transactionId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transaction_tags WHERE transaction_id = ?",
                Integer.class,
                transactionId);
    }

    private Integer countUserTags(Long userId) {
        return jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM tags WHERE user_id = ?",
                Integer.class,
                userId);
    }
}
