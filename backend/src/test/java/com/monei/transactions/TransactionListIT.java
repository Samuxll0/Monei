package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.Currency;
import com.monei.common.error.ApiErrorResponse;
import com.monei.tags.dto.TagResponse;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

@Import(SqlQueryCounter.class)
class TransactionListIT extends AbstractTwoUserIntegrationTest {

    @Autowired
    private SqlQueryCounter sqlQueryCounter;

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void listsAllTransactionTypesOrderedByOccurredOnDescAndIdDescIncludingSameDay() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "200000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "500000.00");
        Long expenseCatId = createCategory(userA.accessToken(), "Alimentación", "EXPENSE", "#F97316", "utensils");
        Long incomeCatId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        TransactionResponse olderExpense = createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("18000.00"),
                        "accountId", cashId,
                        "categoryId", expenseCatId,
                        "occurredOn", "2026-04-01",
                        "note", "Desayuno",
                        "tags", List.of("cafe", "mañana")));

        TransactionResponse sameDayFirst = createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "INCOME",
                        "amount", new BigDecimal("1200000.00"),
                        "accountId", bankId,
                        "categoryId", incomeCatId,
                        "occurredOn", "2026-04-05",
                        "note", "Quincena"));

        TransactionResponse sameDaySecond = createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("150000.00"),
                        "accountId", bankId,
                        "toAccountId", cashId,
                        "occurredOn", "2026-04-05",
                        "note", "Retiro cajero"));

        TransactionResponse sameDayThird = createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("25000.50"),
                        "accountId", cashId,
                        "categoryId", expenseCatId,
                        "occurredOn", "2026-04-05",
                        "note", "Almuerzo",
                        "tags", List.of("trabajo")));

        ResponseEntity<PagedTransactionsResponse> response = getTransactions(userA.accessToken(), 0, 20);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        PagedTransactionsResponse body = response.getBody();
        assertThat(body).isNotNull();
        assertThat(body.page()).isZero();
        assertThat(body.size()).isEqualTo(20);
        assertThat(body.totalElements()).isEqualTo(4);
        assertThat(body.hasNext()).isFalse();

        assertThat(body.content()).extracting(TransactionResponse::id)
                .containsExactly(sameDayThird.id(), sameDaySecond.id(), sameDayFirst.id(), olderExpense.id());

        TransactionResponse latest = body.content().get(0);
        assertThat(latest.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(latest.categoryName()).isEqualTo("Alimentación");
        assertThat(latest.categoryColor()).isEqualTo("#F97316");
        assertThat(latest.categoryIcon()).isEqualTo("utensils");
        assertThat(latest.accountName()).isEqualTo("Efectivo");
        assertThat(latest.note()).isEqualTo("Almuerzo");
        assertThat(latest.amount()).isEqualByComparingTo("25000.50");
        assertThat(latest.tags()).extracting(TagResponse::name).containsExactly("trabajo");

        TransactionResponse transfer = body.content().get(1);
        assertThat(transfer.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(transfer.accountName()).isEqualTo("Banco");
        assertThat(transfer.toAccountName()).isEqualTo("Efectivo");
        assertThat(transfer.categoryId()).isNull();
        assertThat(transfer.categoryName()).isNull();

        TransactionResponse income = body.content().get(2);
        assertThat(income.type()).isEqualTo(TransactionType.INCOME);
        assertThat(income.categoryName()).isEqualTo("Salario");
        assertThat(income.accountName()).isEqualTo("Banco");
    }

    @Test
    void paginatesAllTransactionsWithoutDuplicatesOrOmissions() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long categoryId = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils");

        List<LocalDate> dates = List.of(
                LocalDate.of(2026, 4, 1),
                LocalDate.of(2026, 4, 2),
                LocalDate.of(2026, 4, 2),
                LocalDate.of(2026, 4, 3),
                LocalDate.of(2026, 4, 4),
                LocalDate.of(2026, 4, 4),
                LocalDate.of(2026, 4, 4),
                LocalDate.of(2026, 4, 5),
                LocalDate.of(2026, 4, 6),
                LocalDate.of(2026, 4, 6),
                LocalDate.of(2026, 4, 7));

        List<Long> createdIdsOldestToNewest = new ArrayList<>();
        for (int i = 0; i < dates.size(); i++) {
            TransactionResponse created = createTransaction(
                    userA.accessToken(),
                    Map.of(
                            "type", "EXPENSE",
                            "amount", new BigDecimal((i + 1) * 1000),
                            "accountId", accountId,
                            "categoryId", categoryId,
                            "occurredOn", dates.get(i).toString(),
                            "note", "Movimiento " + (i + 1)));
            createdIdsOldestToNewest.add(created.id());
        }
        List<Long> expectedDescIds = createdIdsOldestToNewest.reversed();

        PagedTransactionsResponse page0 = getTransactions(userA.accessToken(), 0, 4).getBody();
        PagedTransactionsResponse page1 = getTransactions(userA.accessToken(), 1, 4).getBody();
        PagedTransactionsResponse page2 = getTransactions(userA.accessToken(), 2, 4).getBody();

        assertThat(page0).isNotNull();
        assertThat(page1).isNotNull();
        assertThat(page2).isNotNull();

        assertThat(page0.page()).isZero();
        assertThat(page0.size()).isEqualTo(4);
        assertThat(page0.totalElements()).isEqualTo(11);
        assertThat(page0.hasNext()).isTrue();
        assertThat(page0.content()).hasSize(4);

        assertThat(page1.page()).isEqualTo(1);
        assertThat(page1.size()).isEqualTo(4);
        assertThat(page1.totalElements()).isEqualTo(11);
        assertThat(page1.hasNext()).isTrue();
        assertThat(page1.content()).hasSize(4);

        assertThat(page2.page()).isEqualTo(2);
        assertThat(page2.size()).isEqualTo(4);
        assertThat(page2.totalElements()).isEqualTo(11);
        assertThat(page2.hasNext()).isFalse();
        assertThat(page2.content()).hasSize(3);

        List<Long> collectedIds = new ArrayList<>();
        page0.content().forEach(tx -> collectedIds.add(tx.id()));
        page1.content().forEach(tx -> collectedIds.add(tx.id()));
        page2.content().forEach(tx -> collectedIds.add(tx.id()));

        assertThat(collectedIds).containsExactlyElementsOf(expectedDescIds);
        Set<Long> uniqueIds = new HashSet<>(collectedIds);
        assertThat(uniqueIds).hasSize(11);
    }

    @Test
    void capsPageSizeAt100AndRejectsInvalidPaginationParams() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "900000.00");
        Long categoryId = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils");

        batchInsertTransactions(userA.userId(), accountId, categoryId, 105);

        ResponseEntity<PagedTransactionsResponse> cappedPage0 = getTransactions(userA.accessToken(), 0, 250);
        assertThat(cappedPage0.getStatusCode()).isEqualTo(HttpStatus.OK);
        PagedTransactionsResponse body0 = cappedPage0.getBody();
        assertThat(body0).isNotNull();
        assertThat(body0.page()).isZero();
        assertThat(body0.size()).isEqualTo(100);
        assertThat(body0.totalElements()).isEqualTo(105);
        assertThat(body0.hasNext()).isTrue();
        assertThat(body0.content()).hasSize(100);

        ResponseEntity<PagedTransactionsResponse> cappedPage1 = getTransactions(userA.accessToken(), 1, 250);
        assertThat(cappedPage1.getStatusCode()).isEqualTo(HttpStatus.OK);
        PagedTransactionsResponse body1 = cappedPage1.getBody();
        assertThat(body1).isNotNull();
        assertThat(body1.page()).isEqualTo(1);
        assertThat(body1.size()).isEqualTo(100);
        assertThat(body1.hasNext()).isFalse();
        assertThat(body1.content()).hasSize(5);

        ResponseEntity<ApiErrorResponse> negativePage = restTemplate.exchange(
                "/api/v1/transactions?page=-1&size=20",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(negativePage.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(negativePage.getBody()).isNotNull();
        assertThat(negativePage.getBody().code()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<ApiErrorResponse> zeroSize = restTemplate.exchange(
                "/api/v1/transactions?page=0&size=0",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(zeroSize.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(zeroSize.getBody()).isNotNull();
        assertThat(zeroSize.getBody().code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void includesTransactionsFromArchivedAccounts() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long activeAccountId = createAccount(userA.accessToken(), "Banco Principal", "BANK", "400000.00");
        Long archivedAccountId = createAccount(userA.accessToken(), "Billetera Vieja", "DIGITAL_WALLET", "80000.00");
        Long expenseCatId = createCategory(userA.accessToken(), "Servicios", "EXPENSE", "#3B82F6", "smartphone");

        TransactionResponse archivedExpense = createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("12000.00"),
                        "accountId", archivedAccountId,
                        "categoryId", expenseCatId,
                        "occurredOn", "2026-04-02",
                        "note", "Pago con billetera"));

        TransactionResponse archivedTransfer = createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "TRANSFER",
                        "amount", new BigDecimal("30000.00"),
                        "accountId", archivedAccountId,
                        "toAccountId", activeAccountId,
                        "occurredOn", "2026-04-03",
                        "note", "Traslado antes de archivar"));

        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + archivedAccountId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        PagedTransactionsResponse list = getTransactions(userA.accessToken(), 0, 20).getBody();
        assertThat(list).isNotNull();
        assertThat(list.totalElements()).isEqualTo(2);
        assertThat(list.content()).extracting(TransactionResponse::id)
                .containsExactly(archivedTransfer.id(), archivedExpense.id());
        assertThat(list.content().get(0).accountName()).isEqualTo("Billetera Vieja");
        assertThat(list.content().get(0).toAccountName()).isEqualTo("Banco Principal");
        assertThat(list.content().get(1).accountName()).isEqualTo("Billetera Vieja");
    }

    @Test
    void avoidsNPlusOneQueriesWhenListingTransactions() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "800000.00");
        Long expenseCatId = createCategory(userA.accessToken(), "Comida", "EXPENSE", "#F97316", "utensils");
        Long incomeCatId = createCategory(userA.accessToken(), "Salario", "INCOME", "#10B981", "briefcase");

        for (int i = 0; i < 26; i++) {
            Map<String, Object> body = new HashMap<>();
            if (i % 3 == 0) {
                body.put("type", "TRANSFER");
                body.put("accountId", bankId);
                body.put("toAccountId", cashId);
            } else if (i % 3 == 1) {
                body.put("type", "INCOME");
                body.put("accountId", bankId);
                body.put("categoryId", incomeCatId);
            } else {
                body.put("type", "EXPENSE");
                body.put("accountId", cashId);
                body.put("categoryId", expenseCatId);
            }
            body.put("amount", new BigDecimal((i + 1) * 1000));
            body.put("occurredOn", LocalDate.of(2026, 4, 1).plusDays(i % 10).toString());
            body.put("note", "Movimiento " + i);
            body.put("tags", List.of("etiqueta-" + (i % 5), "general"));
            createTransaction(userA.accessToken(), body);
        }

        // Warm-up para evitar ruido de inicialización perezosa
        getTransactions(userA.accessToken(), 0, 1);

        sqlQueryCounter.reset();
        PagedTransactionsResponse pageSize5 = getTransactions(userA.accessToken(), 0, 5).getBody();
        int queriesFor5 = sqlQueryCounter.getCount();

        sqlQueryCounter.reset();
        PagedTransactionsResponse pageSize25 = getTransactions(userA.accessToken(), 0, 25).getBody();
        int queriesFor25 = sqlQueryCounter.getCount();

        assertThat(pageSize5).isNotNull();
        assertThat(pageSize5.content()).hasSize(5);
        assertThat(pageSize25).isNotNull();
        assertThat(pageSize25.content()).hasSize(25);
        assertThat(pageSize25.content()).allSatisfy(tx -> assertThat(tx.tags()).hasSize(2));

        assertThat(queriesFor5).isBetween(1, 4);
        assertThat(queriesFor25).isBetween(1, 4);
        assertThat(queriesFor25).isEqualTo(queriesFor5);
    }

    @Test
    void enforcesTwoUserIsolationAndRejectsUnauthenticatedRequests() {
        ResponseEntity<ApiErrorResponse> unauthenticated = restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.GET,
                new HttpEntity<>(new HttpHeaders()),
                ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura456");

        Long accountA = createAccount(userA.accessToken(), "Efectivo Ana", "CASH", "100000.00");
        Long categoryA = createCategory(userA.accessToken(), "Comida Ana", "EXPENSE", "#F97316", "utensils");
        createTransaction(
                userA.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("25000.00"),
                        "accountId", accountA,
                        "categoryId", categoryA,
                        "occurredOn", "2026-04-05",
                        "note", "Secreto Ana",
                        "tags", List.of("privado-ana")));

        Long accountB = createAccount(userB.accessToken(), "Banco Luis", "BANK", "300000.00");
        Long categoryB = createCategory(userB.accessToken(), "Transporte Luis", "EXPENSE", "#3B82F6", "car");
        TransactionResponse txB = createTransaction(
                userB.accessToken(),
                Map.of(
                        "type", "EXPENSE",
                        "amount", new BigDecimal("8000.00"),
                        "accountId", accountB,
                        "categoryId", categoryB,
                        "occurredOn", "2026-04-05",
                        "note", "Bus Luis",
                        "tags", List.of("transporte")));

        PagedTransactionsResponse listB = getTransactions(userB.accessToken(), 0, 20).getBody();
        assertThat(listB).isNotNull();
        assertThat(listB.totalElements()).isEqualTo(1);
        assertThat(listB.content()).singleElement().satisfies(item -> {
            assertThat(item.id()).isEqualTo(txB.id());
            assertThat(item.note()).isEqualTo("Bus Luis");
            assertThat(item.accountName()).isEqualTo("Banco Luis");
            assertThat(item.tags()).extracting(TagResponse::name).containsExactly("transporte");
        });
    }

    private void batchInsertTransactions(Long userId, Long accountId, Long categoryId, int count) {
        String sql = """
                INSERT INTO transactions
                    (user_id, account_id, category_id, type, to_account_id, amount, currency, occurred_on, note, source, created_at, updated_at)
                VALUES (?, ?, ?, 'EXPENSE', NULL, ?, ?, ?, ?, 'APP', ?, ?)
                """;
        Timestamp now = Timestamp.from(Instant.now());
        List<Object[]> batchArgs = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            batchArgs.add(new Object[] {
                userId,
                accountId,
                categoryId,
                new BigDecimal("1000.00"),
                Currency.COP.name(),
                java.sql.Date.valueOf(LocalDate.of(2026, 4, 1).plusDays(i % 20)),
                "Lote " + i,
                now,
                now
            });
        }
        jdbcTemplate.batchUpdate(sql, batchArgs);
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

    private Long createCategory(String token, String name, String type, String color, String icon) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<CategoryResponse> response = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        Map.of("name", name, "type", type, "color", color, "icon", icon),
                        headers),
                CategoryResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody().id();
    }
}
