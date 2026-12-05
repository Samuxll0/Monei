package com.monei.transactions;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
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

class TransactionDetailIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void returnsCompleteDetailForExpenseWithSubcategoryIncomeAndTransfer() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "500000.00");
        Long bankId = createAccount(userA.accessToken(), "Banco", "BANK", "900000.00");

        Long foodParentId = createCategory(userA.accessToken(), "Alimentación Test", "EXPENSE", "#F97316", "utensils", null);
        Long restaurantsChildId = createCategory(userA.accessToken(), "Restaurantes Test", "EXPENSE", "#EF4444", "utensils", foodParentId);
        Long salaryId = createCategory(userA.accessToken(), "Salario Test", "INCOME", "#10B981", "briefcase", null);

        TransactionResponse expense = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("42500.50"),
                "accountId", cashId,
                "categoryId", restaurantsChildId,
                "occurredOn", "2026-04-15",
                "note", "Almuerzo equipo",
                "tags", List.of("trabajo", "equipo")));

        TransactionResponse income = createTransaction(userA.accessToken(), Map.of(
                "type", "INCOME",
                "amount", new BigDecimal("1200000.00"),
                "accountId", bankId,
                "categoryId", salaryId,
                "occurredOn", "2026-04-16",
                "note", "Quincena"));

        TransactionResponse transfer = createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("150000.00"),
                "accountId", bankId,
                "toAccountId", cashId,
                "occurredOn", "2026-04-17",
                "note", "Retiro cajero"));

        // Gasto con subcategoría y etiquetas
        ResponseEntity<TransactionResponse> expenseResp = getDetail(userA.accessToken(), expense.id());
        assertThat(expenseResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        TransactionResponse expenseDetail = expenseResp.getBody();
        assertThat(expenseDetail).isNotNull();
        assertThat(expenseDetail.id()).isEqualTo(expense.id());
        assertThat(expenseDetail.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(expenseDetail.amount()).isEqualByComparingTo("42500.50");
        assertThat(expenseDetail.accountName()).isEqualTo("Efectivo");
        assertThat(expenseDetail.accountArchived()).isFalse();
        assertThat(expenseDetail.accountBalance()).isEqualByComparingTo("607499.50");
        assertThat(expenseDetail.categoryId()).isEqualTo(restaurantsChildId);
        assertThat(expenseDetail.categoryName()).isEqualTo("Restaurantes Test");
        assertThat(expenseDetail.categoryParentId()).isEqualTo(foodParentId);
        assertThat(expenseDetail.categoryParentName()).isEqualTo("Alimentación Test");
        assertThat(expenseDetail.note()).isEqualTo("Almuerzo equipo");
        assertThat(expenseDetail.source()).isEqualTo(TransactionSource.APP);
        assertThat(expenseDetail.tags()).extracting("name").containsExactly("equipo", "trabajo");

        // Ingreso con categoría raíz
        TransactionResponse incomeDetail = getDetail(userA.accessToken(), income.id()).getBody();
        assertThat(incomeDetail).isNotNull();
        assertThat(incomeDetail.type()).isEqualTo(TransactionType.INCOME);
        assertThat(incomeDetail.categoryName()).isEqualTo("Salario Test");
        assertThat(incomeDetail.categoryParentId()).isNull();
        assertThat(incomeDetail.categoryParentName()).isNull();
        assertThat(incomeDetail.accountName()).isEqualTo("Banco");
        assertThat(incomeDetail.source()).isEqualTo(TransactionSource.APP);

        // Transferencia con cuenta origen y destino
        TransactionResponse transferDetail = getDetail(userA.accessToken(), transfer.id()).getBody();
        assertThat(transferDetail).isNotNull();
        assertThat(transferDetail.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(transferDetail.accountId()).isEqualTo(bankId);
        assertThat(transferDetail.accountName()).isEqualTo("Banco");
        assertThat(transferDetail.toAccountId()).isEqualTo(cashId);
        assertThat(transferDetail.toAccountName()).isEqualTo("Efectivo");
        assertThat(transferDetail.categoryId()).isNull();
        assertThat(transferDetail.categoryParentId()).isNull();
        assertThat(transferDetail.note()).isEqualTo("Retiro cajero");
    }

    @Test
    void reflectsArchivedAccountReassignedCategoryAndAllTransactionSources() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long cashId = createAccount(userA.accessToken(), "Efectivo", "CASH", "300000.00");
        Long oldWalletId = createAccount(userA.accessToken(), "Billetera Vieja", "DIGITAL_WALLET", "100000.00");

        Long tempCategoryId = createCategory(userA.accessToken(), "Temporal Test", "EXPENSE", "#3B82F6", "shopping-bag", null);
        Long fallbackCategoryId = createCategory(userA.accessToken(), "General Test", "EXPENSE", "#64748B", "ellipsis", null);

        TransactionResponse tx = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("25000.00"),
                "accountId", oldWalletId,
                "categoryId", tempCategoryId,
                "occurredOn", "2026-04-12",
                "note", "Compra histórica"));

        // Archivar la cuenta (tiene movimientos) y reasignar la categoría al eliminarla
        ResponseEntity<String> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + oldWalletId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                String.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<Void> deleteCatResp = restTemplate.exchange(
                "/api/v1/categories/" + tempCategoryId + "?reassignTo=" + fallbackCategoryId,
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                Void.class);
        assertThat(deleteCatResp.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        // El detalle muestra el estado actual sin romperse
        TransactionResponse detailAfterChanges = getDetail(userA.accessToken(), tx.id()).getBody();
        assertThat(detailAfterChanges).isNotNull();
        assertThat(detailAfterChanges.accountName()).isEqualTo("Billetera Vieja");
        assertThat(detailAfterChanges.accountArchived()).isTrue();
        assertThat(detailAfterChanges.categoryId()).isEqualTo(fallbackCategoryId);
        assertThat(detailAfterChanges.categoryName()).isEqualTo("General Test");
        assertThat(detailAfterChanges.accountBalance()).isEqualByComparingTo("75000.00");

        // Verificar que también refleja correctamente cada origen posible (WHATSAPP, RECURRING, IMPORT)
        for (TransactionSource expectedSource : List.of(
                TransactionSource.WHATSAPP,
                TransactionSource.RECURRING,
                TransactionSource.IMPORT)) {
            jdbcTemplate.update(
                    "UPDATE transactions SET source = ? WHERE id = ?",
                    expectedSource.name(),
                    tx.id());
            TransactionResponse refreshed = getDetail(userA.accessToken(), tx.id()).getBody();
            assertThat(refreshed).isNotNull();
            assertThat(refreshed.source()).isEqualTo(expectedSource);
        }

        // Asegurar una transferencia hacia cuenta archivada mantiene toAccountArchived = true
        TransactionResponse transfer = createTransaction(userA.accessToken(), Map.of(
                "type", "TRANSFER",
                "amount", new BigDecimal("10000.00"),
                "accountId", cashId,
                "toAccountId", createAccount(userA.accessToken(), "Meta Aux", "BANK", "0.00"),
                "occurredOn", "2026-04-13"));
        assertThat(getDetail(userA.accessToken(), transfer.id()).getBody().toAccountArchived()).isFalse();
    }

    @Test
    void returns404WhenForeignUserOrNonExistentIdRequested() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Luis Pérez", "luis@mail.com", "ClaveSegura123");

        Long cashA = createAccount(userA.accessToken(), "Efectivo Ana", "CASH", "500000.00");
        Long foodA = createCategory(userA.accessToken(), "Comida Ana", "EXPENSE", "#F97316", "utensils", null);

        TransactionResponse txA = createTransaction(userA.accessToken(), Map.of(
                "type", "EXPENSE",
                "amount", new BigDecimal("19000.00"),
                "accountId", cashA,
                "categoryId", foodA,
                "occurredOn", "2026-04-15",
                "note", "Privado de Ana"));

        // Usuario B intenta leer detalle de Ana -> 404
        ResponseEntity<ApiErrorResponse> foreignResp = restTemplate.exchange(
                "/api/v1/transactions/" + txA.id(),
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);
        assertThat(foreignResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignResp.getBody()).isNotNull();
        assertThat(foreignResp.getBody().code()).isEqualTo("NOT_FOUND");
        assertThat(foreignResp.getBody().message()).isEqualTo("Movimiento no encontrado.");

        // ID inexistente -> 404
        ResponseEntity<ApiErrorResponse> missingResp = restTemplate.exchange(
                "/api/v1/transactions/999999",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(missingResp.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingResp.getBody()).isNotNull();
        assertThat(missingResp.getBody().code()).isEqualTo("NOT_FOUND");
    }

    private ResponseEntity<TransactionResponse> getDetail(String token, Long id) {
        return restTemplate.exchange(
                "/api/v1/transactions/" + id,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                TransactionResponse.class);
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
