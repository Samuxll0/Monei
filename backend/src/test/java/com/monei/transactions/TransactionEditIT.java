package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.AccountMovementTotals;
import com.monei.accounts.AccountMovementTotalsProvider;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.tags.TagService;
import com.monei.tags.dto.TagResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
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

class TransactionEditIT extends AbstractTwoUserIntegrationTest {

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
    void editsAmountAccountDateCategoryAndTagsRecalculatingAllBalances() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long bancoId = createAccount(userA.accessToken(), "Banco", "BANK", "200000.00");
        Long efectivoId = createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        Long comidaId = createCategory(userA.accessToken(), "Comida", "EXPENSE");
        Long transporteId = createCategory(userA.accessToken(), "Transporte", "EXPENSE");

        TransactionResponse created = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("20000.00"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01",
                        "note", "Inicial",
                        "tags", List.of("vieja")))
                .getBody();
        assertThat(created).isNotNull();
        assertThat(created.accountBalance()).isEqualByComparingTo("180000.00");

        ResponseEntity<TransactionResponse> editAmountResp = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("35000.50"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01",
                        "note", "Monto editado",
                        "tags", List.of("vieja")),
                TransactionResponse.class);
        assertThat(editAmountResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(editAmountResp.getBody()).isNotNull();
        assertThat(editAmountResp.getBody().accountBalance()).isEqualByComparingTo("164999.50");
        assertAccountBalance(userA.accessToken(), bancoId, "164999.50");
        assertAccountBalance(userA.accessToken(), efectivoId, "100000.00");
        assertTotalBalance(userA.accessToken(), "264999.50");

        ResponseEntity<TransactionResponse> editDateCategoryResp = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("35000.50"),
                        "accountId", bancoId,
                        "categoryId", transporteId,
                        "occurredOn", "2026-04-05",
                        "note", "Fecha y categoría",
                        "tags", List.of("vieja")),
                TransactionResponse.class);
        assertThat(editDateCategoryResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(editDateCategoryResp.getBody()).isNotNull();
        assertThat(editDateCategoryResp.getBody().occurredOn()).isEqualTo(LocalDate.of(2026, 4, 5));
        assertThat(editDateCategoryResp.getBody().categoryId()).isEqualTo(transporteId);
        assertAccountBalance(userA.accessToken(), bancoId, "164999.50");

        ResponseEntity<TransactionResponse> editAccountResp = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("35000.50"),
                        "accountId", efectivoId,
                        "categoryId", transporteId,
                        "occurredOn", "2026-04-05",
                        "note", "Cambiado de cuenta",
                        "tags", List.of("nueva")),
                TransactionResponse.class);
        assertThat(editAccountResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(editAccountResp.getBody()).isNotNull();
        assertThat(editAccountResp.getBody().accountId()).isEqualTo(efectivoId);
        assertThat(editAccountResp.getBody().accountBalance()).isEqualByComparingTo("64999.50");
        assertThat(editAccountResp.getBody().tags()).extracting(TagResponse::name).containsExactly("nueva");

        assertAccountBalance(userA.accessToken(), bancoId, "200000.00");
        assertAccountBalance(userA.accessToken(), efectivoId, "64999.50");
        assertTotalBalance(userA.accessToken(), "264999.50");

        ResponseEntity<TransactionResponse> clearTagsResp = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("35000.50"),
                        "accountId", efectivoId,
                        "categoryId", transporteId,
                        "occurredOn", "2026-04-05",
                        "tags", List.of()),
                TransactionResponse.class);
        assertThat(clearTagsResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(clearTagsResp.getBody()).isNotNull();
        assertThat(clearTagsResp.getBody().tags()).isEmpty();
    }

    @Test
    void convertsBetweenExpenseIncomeAndTransferAndChangesTransferDestination() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long bancoId = createAccount(userA.accessToken(), "Banco", "BANK", "200000.00");
        Long efectivoId = createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        Long billeteraId = createAccount(userA.accessToken(), "Billetera", "DIGITAL_WALLET", "50000.00");
        Long comidaId = createCategory(userA.accessToken(), "Comida", "EXPENSE");
        Long salarioId = createCategory(userA.accessToken(), "Salario", "INCOME");

        TransactionResponse created = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("25000.00"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01"))
                .getBody();
        assertThat(created).isNotNull();
        assertAccountBalance(userA.accessToken(), bancoId, "175000.00");
        assertTotalBalance(userA.accessToken(), "325000.00");

        ResponseEntity<TransactionResponse> toIncome = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("25000.00"),
                        "accountId", bancoId,
                        "categoryId", salarioId,
                        "occurredOn", "2026-04-01"),
                TransactionResponse.class);
        assertThat(toIncome.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(toIncome.getBody()).isNotNull();
        assertThat(toIncome.getBody().type()).isEqualTo(TransactionType.INCOME);
        assertAccountBalance(userA.accessToken(), bancoId, "225000.00");
        assertTotalBalance(userA.accessToken(), "375000.00");

        Map<String, Object> toTransferBody = new HashMap<>();
        toTransferBody.put("type", "TRANSFER");
        toTransferBody.put("amount", new BigDecimal("25000.00"));
        toTransferBody.put("accountId", bancoId);
        toTransferBody.put("toAccountId", efectivoId);
        toTransferBody.put("occurredOn", "2026-04-02");
        ResponseEntity<TransactionResponse> toTransfer = putTransaction(
                userA.accessToken(), created.id(), toTransferBody, TransactionResponse.class);
        assertThat(toTransfer.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(toTransfer.getBody()).isNotNull();
        assertThat(toTransfer.getBody().type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(toTransfer.getBody().categoryId()).isNull();
        assertThat(toTransfer.getBody().accountBalance()).isEqualByComparingTo("175000.00");
        assertThat(toTransfer.getBody().toAccountBalance()).isEqualByComparingTo("125000.00");
        assertAccountBalance(userA.accessToken(), bancoId, "175000.00");
        assertAccountBalance(userA.accessToken(), efectivoId, "125000.00");
        assertAccountBalance(userA.accessToken(), billeteraId, "50000.00");
        assertTotalBalance(userA.accessToken(), "350000.00");

        Map<Long, AccountMovementTotals> totalsDuringTransfer =
                movementTotalsProvider.findTotalsByUserId(userA.userId());
        assertThat(totalsDuringTransfer.get(bancoId).income()).isEqualByComparingTo("0.00");
        assertThat(totalsDuringTransfer.get(bancoId).expense()).isEqualByComparingTo("0.00");
        assertThat(totalsDuringTransfer.get(efectivoId).income()).isEqualByComparingTo("0.00");
        assertThat(totalsDuringTransfer.get(efectivoId).expense()).isEqualByComparingTo("0.00");

        Map<String, Object> changeDestBody = new HashMap<>();
        changeDestBody.put("type", "TRANSFER");
        changeDestBody.put("amount", new BigDecimal("40000.00"));
        changeDestBody.put("accountId", bancoId);
        changeDestBody.put("toAccountId", billeteraId);
        changeDestBody.put("occurredOn", "2026-04-03");
        ResponseEntity<TransactionResponse> changedDest = putTransaction(
                userA.accessToken(), created.id(), changeDestBody, TransactionResponse.class);
        assertThat(changedDest.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertAccountBalance(userA.accessToken(), bancoId, "160000.00");
        assertAccountBalance(userA.accessToken(), efectivoId, "100000.00");
        assertAccountBalance(userA.accessToken(), billeteraId, "90000.00");
        assertTotalBalance(userA.accessToken(), "350000.00");

        ResponseEntity<TransactionResponse> backToExpense = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-04"),
                TransactionResponse.class);
        assertThat(backToExpense.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(backToExpense.getBody()).isNotNull();
        assertThat(backToExpense.getBody().type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(backToExpense.getBody().toAccountId()).isNull();
        assertAccountBalance(userA.accessToken(), bancoId, "190000.00");
        assertAccountBalance(userA.accessToken(), efectivoId, "100000.00");
        assertAccountBalance(userA.accessToken(), billeteraId, "50000.00");
        assertTotalBalance(userA.accessToken(), "340000.00");

        Map<Long, AccountMovementTotals> totalsAfterExpense =
                movementTotalsProvider.findTotalsByUserId(userA.userId());
        assertThat(totalsAfterExpense.get(bancoId).expense()).isEqualByComparingTo("10000.00");
        assertThat(totalsAfterExpense.get(bancoId).outgoingTransfers()).isEqualByComparingTo("0.00");
    }

    @Test
    void allowsKeepingOriginalArchivedAccountButRejectsMovingOrTransferringToArchivedAccount() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long activeAccount = createAccount(userA.accessToken(), "Banco", "BANK", "100000.00");
        Long archivedAccount = createAccount(userA.accessToken(), "Cuenta Vieja", "CASH", "50000.00");
        Long usdAccount = createAccount(userA.accessToken(), "Banco USD", "BANK", "500.00");
        jdbcTemplate.update("UPDATE accounts SET currency = 'USD' WHERE id = ?", usdAccount);
        Long comidaId = createCategory(userA.accessToken(), "Comida", "EXPENSE");
        Long salarioId = createCategory(userA.accessToken(), "Salario", "INCOME");

        TransactionResponse txOnOld = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("10000.00"),
                        "accountId", archivedAccount,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01"))
                .getBody();
        assertThat(txOnOld).isNotNull();

        TransactionResponse txOnActive = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", activeAccount,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01"))
                .getBody();
        assertThat(txOnActive).isNotNull();

        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + archivedAccount,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<TransactionResponse> editSameArchivedOk = putTransaction(
                userA.accessToken(),
                txOnOld.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("12000.00"),
                        "accountId", archivedAccount,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01",
                        "note", "Editado sobre cuenta archivada original"),
                TransactionResponse.class);
        assertThat(editSameArchivedOk.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(editSameArchivedOk.getBody()).isNotNull();
        assertThat(editSameArchivedOk.getBody().accountBalance()).isEqualByComparingTo("38000.00");

        ResponseEntity<ApiErrorResponse> moveToArchivedResp = putTransaction(
                userA.accessToken(),
                txOnActive.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", archivedAccount,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(moveToArchivedResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(moveToArchivedResp.getBody()).isNotNull();
        assertThat(moveToArchivedResp.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");

        ResponseEntity<ApiErrorResponse> transferToArchivedDestResp = putTransaction(
                userA.accessToken(),
                txOnActive.id(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", activeAccount,
                        "toAccountId", archivedAccount,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(transferToArchivedDestResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(transferToArchivedDestResp.getBody()).isNotNull();
        assertThat(transferToArchivedDestResp.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");

        ResponseEntity<ApiErrorResponse> wrongCategoryResp = putTransaction(
                userA.accessToken(),
                txOnActive.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", activeAccount,
                        "categoryId", salarioId,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(wrongCategoryResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrongCategoryResp.getBody()).isNotNull();
        assertThat(wrongCategoryResp.getBody().code()).isEqualTo("CATEGORY_TYPE_MISMATCH");

        ResponseEntity<ApiErrorResponse> diffCurrencyResp = putTransaction(
                userA.accessToken(),
                txOnActive.id(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("15000.00"),
                        "accountId", activeAccount,
                        "toAccountId", usdAccount,
                        "occurredOn", "2026-04-01"),
                ApiErrorResponse.class);
        assertThat(diffCurrencyResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(diffCurrencyResp.getBody()).isNotNull();
        assertThat(diffCurrencyResp.getBody().code()).isEqualTo("CURRENCY_MISMATCH");
    }

    @Test
    void rollsBackEditCompletelyWhenMidEditTagAttachmentFails() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long bancoId = createAccount(userA.accessToken(), "Banco", "BANK", "200000.00");
        Long efectivoId = createAccount(userA.accessToken(), "Efectivo", "CASH", "100000.00");
        Long comidaId = createCategory(userA.accessToken(), "Comida", "EXPENSE");
        Long salarioId = createCategory(userA.accessToken(), "Salario", "INCOME");

        TransactionResponse created = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("20000.00"),
                        "accountId", bancoId,
                        "categoryId", comidaId,
                        "occurredOn", "2026-04-01",
                        "note", "Nota original",
                        "tags", List.of("original")))
                .getBody();
        assertThat(created).isNotNull();

        doThrow(new RuntimeException("Fallo simulado a mitad de edición"))
                .when(tagService)
                .attachTagsToTransaction(eq(userA.userId()), eq(created.id()), eq(List.of("forzar-rollback-edit")));

        ResponseEntity<ApiErrorResponse> failedEditResp = putTransaction(
                userA.accessToken(),
                created.id(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("99999.00"),
                        "accountId", efectivoId,
                        "categoryId", salarioId,
                        "occurredOn", "2026-04-10",
                        "note", "No debe persistirse",
                        "tags", List.of("forzar-rollback-edit")),
                ApiErrorResponse.class);
        assertThat(failedEditResp.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        ResponseEntity<TransactionResponse> currentResp = restTemplate.exchange(
                "/api/v1/transactions/" + created.id(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                TransactionResponse.class);
        assertThat(currentResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TransactionResponse current = currentResp.getBody();
        assertThat(current).isNotNull();
        assertThat(current.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(current.amount()).isEqualByComparingTo("20000.00");
        assertThat(current.accountId()).isEqualTo(bancoId);
        assertThat(current.categoryId()).isEqualTo(comidaId);
        assertThat(current.occurredOn()).isEqualTo(LocalDate.of(2026, 4, 1));
        assertThat(current.note()).isEqualTo("Nota original");
        assertThat(current.tags()).extracting(TagResponse::name).containsExactly("original");

        assertAccountBalance(userA.accessToken(), bancoId, "180000.00");
        assertAccountBalance(userA.accessToken(), efectivoId, "100000.00");
    }

    @Test
    void enforcesTwoUserIsolationWith404OnGetAndPut() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA = createAccount(userA.accessToken(), "Banco Ana", "BANK", "150000.00");
        Long comidaA = createCategory(userA.accessToken(), "Comida", "EXPENSE");
        Long accountB = createAccount(userB.accessToken(), "Banco Luis", "BANK", "90000.00");
        Long comidaB = createCategory(userB.accessToken(), "Comida", "EXPENSE");

        TransactionResponse txA = postTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("20000.00"),
                        "accountId", accountA,
                        "categoryId", comidaA,
                        "occurredOn", "2026-04-01"))
                .getBody();
        assertThat(txA).isNotNull();

        ResponseEntity<ApiErrorResponse> getForeignResp = restTemplate.exchange(
                "/api/v1/transactions/" + txA.id(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userB.accessToken())),
                ApiErrorResponse.class);
        assertThat(getForeignResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(getForeignResp.getBody()).isNotNull();
        assertThat(getForeignResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> putForeignTxResp = putTransaction(
                userB.accessToken(),
                txA.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("1000.00"),
                        "accountId", accountB,
                        "categoryId", comidaB,
                        "occurredOn", "2026-04-02"),
                ApiErrorResponse.class);
        assertThat(putForeignTxResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(putForeignTxResp.getBody()).isNotNull();
        assertThat(putForeignTxResp.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> putOwnTxWithForeignAccountResp = putTransaction(
                userA.accessToken(),
                txA.id(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("1000.00"),
                        "accountId", accountB,
                        "categoryId", comidaA,
                        "occurredOn", "2026-04-02"),
                ApiErrorResponse.class);
        assertThat(putOwnTxWithForeignAccountResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        assertAccountBalance(userA.accessToken(), accountA, "130000.00");
        assertAccountBalance(userB.accessToken(), accountB, "90000.00");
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

    private <T> ResponseEntity<T> putTransaction(
            String token, Long id, Map<String, Object> body, Class<T> responseType) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(
                "/api/v1/transactions/" + id,
                HttpMethod.PUT,
                new HttpEntity<>(body, headers),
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

    private void assertAccountBalance(String token, Long accountId, String expected) {
        AccountsListResponse accounts = restTemplate.exchange(
                "/api/v1/accounts?includeArchived=true",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                AccountsListResponse.class)
                .getBody();
        assertThat(accounts).isNotNull();
        assertThat(accounts.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(accountId);
            assertThat(account.balance()).isEqualByComparingTo(expected);
        });
    }

    private void assertTotalBalance(String token, String expectedTotal) {
        AccountsListResponse accounts = restTemplate.exchange(
                "/api/v1/accounts",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                AccountsListResponse.class)
                .getBody();
        assertThat(accounts).isNotNull();
        assertThat(accounts.summary().totalBalance()).isEqualByComparingTo(expectedTotal);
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
}
