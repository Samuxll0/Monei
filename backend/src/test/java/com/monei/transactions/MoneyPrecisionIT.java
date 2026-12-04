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

class MoneyPrecisionIT extends AbstractTwoUserIntegrationTest {

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void addsAndSubtractsPointTenAndPointTwentyExactlyAndSupportsHugeValidAmount() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Cuenta Precisión", "BANK", "0.00");
        Long secondAccountId = createAccount(userA.accessToken(), "Cuenta Enorme", "BANK", "0.00");
        Long incomeCatId = createCategory(userA.accessToken(), "Salario", "INCOME");
        Long expenseCatId = createCategory(userA.accessToken(), "Comida", "EXPENSE");

        ResponseEntity<TransactionResponse> income1 = postRawJson(
                userA.accessToken(),
                """
                {"type":"INCOME","amount":"0.10","accountId":%d,"categoryId":%d,"occurredOn":"2026-04-01"}
                """.formatted(accountId, incomeCatId),
                TransactionResponse.class);
        assertThat(income1.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(income1.getBody()).isNotNull();
        assertThat(income1.getBody().accountBalance()).isEqualByComparingTo("0.10");

        ResponseEntity<TransactionResponse> income2 = postRawJson(
                userA.accessToken(),
                """
                {"type":"INCOME","amount":"0.20","accountId":%d,"categoryId":%d,"occurredOn":"2026-04-01"}
                """.formatted(accountId, incomeCatId),
                TransactionResponse.class);
        assertThat(income2.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(income2.getBody()).isNotNull();
        assertThat(income2.getBody().accountBalance()).isEqualByComparingTo("0.30");

        AccountsListResponse accountsAfterIncomes = getAccounts(userA.accessToken());
        assertThat(accountsAfterIncomes.accounts()).anySatisfy(account -> {
            assertThat(account.id()).isEqualTo(accountId);
            assertThat(account.balance()).isEqualByComparingTo("0.30");
        });

        ResponseEntity<TransactionResponse> expense = postRawJson(
                userA.accessToken(),
                """
                {"type":"EXPENSE","amount":"0.10","accountId":%d,"categoryId":%d,"occurredOn":"2026-04-01"}
                """.formatted(accountId, expenseCatId),
                TransactionResponse.class);
        assertThat(expense.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(expense.getBody()).isNotNull();
        assertThat(expense.getBody().accountBalance()).isEqualByComparingTo("0.20");

        ResponseEntity<TransactionResponse> maxAllowed = postRawJson(
                userA.accessToken(),
                """
                {"type":"INCOME","amount":"999999999999.99","accountId":%d,"categoryId":%d,"occurredOn":"2026-04-01"}
                """.formatted(secondAccountId, incomeCatId),
                TransactionResponse.class);
        assertThat(maxAllowed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(maxAllowed.getBody()).isNotNull();
        assertThat(maxAllowed.getBody().amount()).isEqualByComparingTo("999999999999.99");
        assertThat(maxAllowed.getBody().accountBalance()).isEqualByComparingTo("999999999999.99");
    }

    @Test
    void rejectsZeroNegativeThreeDecimalsScientificNotationLettersAndTrillionOrMore() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        Long accountId = createAccount(userA.accessToken(), "Efectivo", "CASH", "50000.00");
        Long expenseCatId = createCategory(userA.accessToken(), "Comida", "EXPENSE");

        for (String rawAmount : List.of(
                "0",
                "0.00",
                "-10.00",
                "12.345",
                "12.300",
                "1000000000000",
                "1e5",
                "\"1e5\"",
                "\"abc\"",
                "\"$20.000,50\"")) {
            ResponseEntity<ApiErrorResponse> resp = postRawJson(
                    userA.accessToken(),
                    """
                    {"type":"EXPENSE","amount":%s,"accountId":%d,"categoryId":%d,"occurredOn":"2026-04-01"}
                    """.formatted(rawAmount, accountId, expenseCatId),
                    ApiErrorResponse.class);
            assertThat(resp.getStatusCode()).as("raw amount %s", rawAmount).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(resp.getBody()).isNotNull();
            assertThat(resp.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }
    }

    private <T> ResponseEntity<T> postRawJson(String token, String rawJson, Class<T> responseType) {
        HttpHeaders headers = bearerHeaders(token);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return restTemplate.exchange(
                "/api/v1/transactions",
                HttpMethod.POST,
                new HttpEntity<>(rawJson, headers),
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
        AccountsListResponse body = restTemplate.exchange(
                "/api/v1/accounts",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(token)),
                AccountsListResponse.class)
                .getBody();
        assertThat(body).isNotNull();
        return body;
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
