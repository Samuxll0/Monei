package com.monei.accounts;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.common.Currency;
import com.monei.common.error.ApiErrorResponse;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

class AccountIT extends AbstractTwoUserIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private AccountRepository accountRepository;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
    }

    @Test
    void createsAllFourAccountTypesMarksFirstAsDefaultAndStoresExactDecimalWithoutTransactions() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<AccountResponse> cashResponse = postJson(
                userA.accessToken(),
                """
                {"name":"  Efectivo diario  ","type":"CASH","initialBalance":123456.78}
                """,
                AccountResponse.class);
        assertThat(cashResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        AccountResponse cash = cashResponse.getBody();
        assertThat(cash).isNotNull();
        assertThat(cash.name()).isEqualTo("Efectivo diario");
        assertThat(cash.type()).isEqualTo(AccountType.CASH);
        assertThat(cash.currency()).isEqualTo(Currency.COP);
        assertThat(cash.initialBalance()).isEqualByComparingTo("123456.78");
        assertThat(cash.archived()).isFalse();
        assertThat(cash.isDefault()).isTrue();

        ResponseEntity<AccountResponse> bankResponse = postJson(
                userA.accessToken(),
                """
                {"name":"Cuenta Banco","type":"BANK"}
                """,
                AccountResponse.class);
        assertThat(bankResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(bankResponse.getBody()).isNotNull();
        assertThat(bankResponse.getBody().type()).isEqualTo(AccountType.BANK);
        assertThat(bankResponse.getBody().initialBalance()).isEqualByComparingTo("0.00");
        assertThat(bankResponse.getBody().isDefault()).isFalse();

        ResponseEntity<AccountResponse> walletResponse = postJson(
                userA.accessToken(),
                """
                {"name":"Nequi","type":"DIGITAL_WALLET","initialBalance":50000.00}
                """,
                AccountResponse.class);
        assertThat(walletResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(walletResponse.getBody()).isNotNull();
        assertThat(walletResponse.getBody().type()).isEqualTo(AccountType.DIGITAL_WALLET);
        assertThat(walletResponse.getBody().isDefault()).isFalse();

        ResponseEntity<AccountResponse> cardResponse = postJson(
                userA.accessToken(),
                """
                {"name":"Tarjeta Visa","type":"CARD","initialBalance":-250000.25}
                """,
                AccountResponse.class);
        assertThat(cardResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(cardResponse.getBody()).isNotNull();
        assertThat(cardResponse.getBody().type()).isEqualTo(AccountType.CARD);
        assertThat(cardResponse.getBody().initialBalance()).isEqualByComparingTo("-250000.25");
        assertThat(cardResponse.getBody().isDefault()).isFalse();

        // Verifica precisión DECIMAL(19,2) directamente en MySQL y ausencia de movimientos creados.
        BigDecimal storedCashBalance = jdbcTemplate.queryForObject(
                "SELECT initial_balance FROM accounts WHERE id = ?",
                BigDecimal.class,
                cash.id());
        assertThat(storedCashBalance).isEqualByComparingTo("123456.78");

        BigDecimal storedCardBalance = jdbcTemplate.queryForObject(
                "SELECT initial_balance FROM accounts WHERE id = ?",
                BigDecimal.class,
                cardResponse.getBody().id());
        assertThat(storedCardBalance).isEqualByComparingTo("-250000.25");

        Integer transactionsCount = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM transactions", Integer.class);
        assertThat(transactionsCount).isZero();
    }

    @Test
    void rejectsMissingBlankTooLongNameAndDuplicateActiveNameIgnoringCase() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String payload : List.of(
                """
                {"name":"","type":"CASH","initialBalance":0}
                """,
                """
                {"name":"    ","type":"CASH","initialBalance":0}
                """,
                """
                {"type":"CASH","initialBalance":0}
                """,
                """
                {"name":"%s","type":"CASH","initialBalance":0}
                """.formatted("a".repeat(51)))) {
            ResponseEntity<ApiErrorResponse> response = postJson(userA.accessToken(), payload, ApiErrorResponse.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }

        ResponseEntity<AccountResponse> first = postJson(
                userA.accessToken(),
                """
                {"name":"Efectivo","type":"CASH","initialBalance":10000}
                """,
                AccountResponse.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<ApiErrorResponse> duplicate = postJson(
                userA.accessToken(),
                """
                {"name":"efectivo","type":"BANK","initialBalance":5000}
                """,
                ApiErrorResponse.class);
        assertThat(duplicate.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicate.getBody()).isNotNull();
        assertThat(duplicate.getBody().code()).isEqualTo("ACCOUNT_NAME_ALREADY_EXISTS");
    }

    @Test
    void rejectsInvalidTypeNegativeNonCardBalanceMoreThanTwoDecimalsAndScientificNotation() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String invalidPayload : List.of(
                """
                {"name":"Cripto","type":"CRYPTO","initialBalance":100}
                """,
                """
                {"name":"Efectivo Negativo","type":"CASH","initialBalance":-10.00}
                """,
                """
                {"name":"Banco Negativo","type":"BANK","initialBalance":-0.01}
                """,
                """
                {"name":"Billetera Negativa","type":"DIGITAL_WALLET","initialBalance":-500}
                """,
                """
                {"name":"Tres Decimales","type":"CASH","initialBalance":100.123}
                """,
                """
                {"name":"Notacion Cientifica","type":"CASH","initialBalance":1e5}
                """)) {
            ResponseEntity<ApiErrorResponse> response = postJson(
                    userA.accessToken(),
                    invalidPayload,
                    ApiErrorResponse.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }

        assertThat(accountRepository.findAllByUserId(userA.userId())).isEmpty();
    }

    @Test
    void twoUsersCanUseSameAccountNameAndBodyUserIdIsIgnored() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        ResponseEntity<AccountResponse> accountA = postJson(
                userA.accessToken(),
                """
                {"name":"Efectivo","type":"CASH","initialBalance":20000.00}
                """,
                AccountResponse.class);
        assertThat(accountA.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(accountA.getBody()).isNotNull();
        assertThat(accountA.getBody().isDefault()).isTrue();

        // Usuario B envía userId de A en el payload: debe ignorarse y pertenecer solo a B.
        HttpRequest requestB = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/accounts"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + userB.accessToken())
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(
                        """
                        {"userId":%d,"name":"Efectivo","type":"CASH","initialBalance":35000.00}
                        """.formatted(userA.userId())))
                .build();

        HttpResponse<String> responseB = httpClient.send(requestB, HttpResponse.BodyHandlers.ofString());
        assertThat(responseB.statusCode()).isEqualTo(201);
        assertThat(responseB.body()).contains("\"isDefault\":true");

        List<Account> accountsOfA = accountRepository.findAllByUserId(userA.userId());
        List<Account> accountsOfB = accountRepository.findAllByUserId(userB.userId());
        assertThat(accountsOfA).hasSize(1);
        assertThat(accountsOfA.getFirst().getInitialBalance()).isEqualByComparingTo("20000.00");
        assertThat(accountsOfB).hasSize(1);
        assertThat(accountsOfB.getFirst().getName()).isEqualTo("Efectivo");
        assertThat(accountsOfB.getFirst().getUserId()).isEqualTo(userB.userId());
        assertThat(accountsOfB.getFirst().isDefault()).isTrue();
    }

    @Test
    void rejectsUnauthenticatedCreateAccountWith401() {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<ApiErrorResponse> response = restTemplate.postForEntity(
                "/api/v1/accounts",
                new HttpEntity<>(
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":1000}
                        """,
                        headers),
                ApiErrorResponse.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().code()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void listsActiveAccountsWithBalancesAndTotalExcludingArchivedByDefault() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        postJson(
                userA.accessToken(),
                """
                {"name":"Efectivo","type":"CASH","initialBalance":100000.10}
                """,
                AccountResponse.class);
        postJson(
                userA.accessToken(),
                """
                {"name":"Banco","type":"BANK","initialBalance":50000.20}
                """,
                AccountResponse.class);
        postJson(
                userA.accessToken(),
                """
                {"name":"Tarjeta","type":"CARD","initialBalance":-20000.00}
                """,
                AccountResponse.class);
        AccountResponse archivedAccount = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Cuenta Vieja","type":"BANK","initialBalance":999999.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(archivedAccount).isNotNull();
        jdbcTemplate.update("UPDATE accounts SET archived = TRUE WHERE id = ?", archivedAccount.id());

        ResponseEntity<AccountsListResponse> activeList = getAccounts(userA.accessToken(), "/api/v1/accounts");
        assertThat(activeList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(activeList.getBody()).isNotNull();
        assertThat(activeList.getBody().accounts())
                .extracting(AccountWithBalanceResponse::name)
                .containsExactly("Efectivo", "Banco", "Tarjeta");
        assertThat(activeList.getBody().accounts())
                .extracting(AccountWithBalanceResponse::balance)
                .containsExactly(
                        new BigDecimal("100000.10"),
                        new BigDecimal("50000.20"),
                        new BigDecimal("-20000.00"));
        assertThat(activeList.getBody().summary().totalBalance()).isEqualByComparingTo("130000.30");
        assertThat(activeList.getBody().summary().currency()).isEqualTo(Currency.COP);
        assertThat(activeList.getBody().summary().hasMultipleCurrencies()).isFalse();
        assertThat(activeList.getBody().summary().warning()).isNull();

        ResponseEntity<AccountsListResponse> withArchived =
                getAccounts(userA.accessToken(), "/api/v1/accounts?includeArchived=true");
        assertThat(withArchived.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(withArchived.getBody()).isNotNull();
        assertThat(withArchived.getBody().accounts())
                .extracting(AccountWithBalanceResponse::name)
                .containsExactly("Efectivo", "Banco", "Tarjeta", "Cuenta Vieja");
        assertThat(withArchived.getBody().summary().totalBalance()).isEqualByComparingTo("130000.30");
    }

    @Test
    void listAccountsWithMultipleCurrenciesSumsOnlyMainCurrencyAndReturnsWarning() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        postJson(
                userA.accessToken(),
                """
                {"name":"Efectivo COP","type":"CASH","initialBalance":100000.00,"currency":"COP"}
                """,
                AccountResponse.class);
        postJson(
                userA.accessToken(),
                """
                {"name":"Cuenta USD","type":"BANK","initialBalance":50.00,"currency":"USD"}
                """,
                AccountResponse.class);

        ResponseEntity<AccountsListResponse> response = getAccounts(userA.accessToken(), "/api/v1/accounts");
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().accounts()).hasSize(2);
        assertThat(response.getBody().summary().totalBalance()).isEqualByComparingTo("100000.00");
        assertThat(response.getBody().summary().currency()).isEqualTo(Currency.COP);
        assertThat(response.getBody().summary().hasMultipleCurrencies()).isTrue();
        assertThat(response.getBody().summary().warning()).isNotBlank();
    }

    @Test
    void twoUsersCannotSeeEachOthersAccountsOrTotals() {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        postJson(
                userA.accessToken(),
                """
                {"name":"Cuenta Privada Uno","type":"BANK","initialBalance":750000.00}
                """,
                AccountResponse.class);

        ResponseEntity<AccountsListResponse> responseB = getAccounts(userB.accessToken(), "/api/v1/accounts");
        assertThat(responseB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(responseB.getBody()).isNotNull();
        assertThat(responseB.getBody().accounts()).isEmpty();
        assertThat(responseB.getBody().summary().totalBalance()).isEqualByComparingTo("0.00");

        ResponseEntity<AccountsListResponse> responseBArchived =
                getAccounts(userB.accessToken(), "/api/v1/accounts?includeArchived=true");
        assertThat(responseBArchived.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(responseBArchived.getBody()).isNotNull();
        assertThat(responseBArchived.getBody().accounts()).isEmpty();
        assertThat(responseBArchived.getBody().summary().totalBalance()).isEqualByComparingTo("0.00");

        ResponseEntity<ApiErrorResponse> unauthenticated =
                restTemplate.getForEntity("/api/v1/accounts", ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticated.getBody()).isNotNull();
        assertThat(unauthenticated.getBody().code()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    @Disabled("Se habilita en HU-5.1 al agregar columnas type y to_account_id en transactions")
    void calculatesBalancesWithIncomesExpensesAndTransfers() {
        // Preparada para HU-5.1: verificar saldo = inicial + ingresos - gastos + transf. entrantes - transf. salientes.
    }

    private ResponseEntity<AccountsListResponse> getAccounts(String accessToken, String url) {
        return restTemplate.exchange(
                url,
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                AccountsListResponse.class);
    }

    private <T> ResponseEntity<T> postJson(String accessToken, String jsonBody, Class<T> responseType) {
        HttpHeaders headers = bearerHeaders(accessToken);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));
        return restTemplate.postForEntity("/api/v1/accounts", new HttpEntity<>(jsonBody, headers), responseType);
    }
}
