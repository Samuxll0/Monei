package com.monei.accounts;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.accounts.dto.DeleteAccountResponse;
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

    @Autowired
    private ObjectMapper objectMapper;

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

    @Test
    void updatesAccountNameAndTypeWithoutAlteringBalanceOrInitialBalance() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        AccountResponse created = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":125000.50}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(created).isNotNull();

        AccountsListResponse before = getAccounts(userA.accessToken(), "/api/v1/accounts").getBody();
        assertThat(before).isNotNull();
        assertThat(before.summary().totalBalance()).isEqualByComparingTo("125000.50");

        HttpResponse<String> patchBoth = patchJson(
                userA.accessToken(),
                created.id(),
                """
                {"name":"  Efectivo Casa  ","type":"BANK"}
                """);
        assertThat(patchBoth.statusCode()).isEqualTo(200);
        AccountWithBalanceResponse updatedBoth =
                objectMapper.readValue(patchBoth.body(), AccountWithBalanceResponse.class);
        assertThat(updatedBoth.name()).isEqualTo("Efectivo Casa");
        assertThat(updatedBoth.type()).isEqualTo(AccountType.BANK);
        assertThat(updatedBoth.initialBalance()).isEqualByComparingTo("125000.50");
        assertThat(updatedBoth.balance()).isEqualByComparingTo("125000.50");

        // Editar conservando el mismo nombre (distintas mayúsculas) y cambiando solo tipo no da conflicto.
        HttpResponse<String> patchSameName = patchJson(
                userA.accessToken(),
                created.id(),
                """
                {"name":"efectivo casa","type":"DIGITAL_WALLET"}
                """);
        assertThat(patchSameName.statusCode()).isEqualTo(200);
        AccountWithBalanceResponse updatedSameName =
                objectMapper.readValue(patchSameName.body(), AccountWithBalanceResponse.class);
        assertThat(updatedSameName.name()).isEqualTo("efectivo casa");
        assertThat(updatedSameName.type()).isEqualTo(AccountType.DIGITAL_WALLET);
        assertThat(updatedSameName.balance()).isEqualByComparingTo("125000.50");

        AccountsListResponse after = getAccounts(userA.accessToken(), "/api/v1/accounts").getBody();
        assertThat(after).isNotNull();
        assertThat(after.accounts()).hasSize(1);
        assertThat(after.accounts().getFirst().name()).isEqualTo("efectivo casa");
        assertThat(after.accounts().getFirst().type()).isEqualTo(AccountType.DIGITAL_WALLET);
        assertThat(after.accounts().getFirst().balance()).isEqualByComparingTo("125000.50");
        assertThat(after.summary().totalBalance()).isEqualByComparingTo("125000.50");
    }

    @Test
    void rejectsInvalidOrDuplicateNameAndInvalidTypeOnUpdate() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        AccountResponse first = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":10000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse second = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Banco","type":"BANK","initialBalance":20000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();

        for (String invalidPayload : List.of(
                """
                {"name":""}
                """,
                """
                {"name":"    "}
                """,
                """
                {"name":"%s"}
                """.formatted("a".repeat(51)),
                """
                {"type":"CRYPTO"}
                """)) {
            HttpResponse<String> response = patchJson(userA.accessToken(), first.id(), invalidPayload);
            assertThat(response.statusCode()).isEqualTo(400);
            ApiErrorResponse error = objectMapper.readValue(response.body(), ApiErrorResponse.class);
            assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
        }

        HttpResponse<String> duplicate = patchJson(
                userA.accessToken(),
                first.id(),
                """
                {"name":"banco","type":"DIGITAL_WALLET"}
                """);
        assertThat(duplicate.statusCode()).isEqualTo(409);
        ApiErrorResponse conflict = objectMapper.readValue(duplicate.body(), ApiErrorResponse.class);
        assertThat(conflict.code()).isEqualTo("ACCOUNT_NAME_ALREADY_EXISTS");

        Account unchanged = accountRepository.findByIdAndUserId(first.id(), userA.userId()).orElseThrow();
        assertThat(unchanged.getName()).isEqualTo("Efectivo");
        assertThat(unchanged.getType()).isEqualTo(AccountType.CASH);
    }

    @Test
    void ignoresInitialBalanceAndCurrencyOnUpdate() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        AccountResponse created = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":45000.75}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(created).isNotNull();

        HttpResponse<String> patchWithIgnoredFields = patchJson(
                userA.accessToken(),
                created.id(),
                """
                {"name":"Efectivo Editado","initialBalance":999999.99,"currency":"USD"}
                """);
        assertThat(patchWithIgnoredFields.statusCode()).isEqualTo(200);
        AccountWithBalanceResponse updated =
                objectMapper.readValue(patchWithIgnoredFields.body(), AccountWithBalanceResponse.class);
        assertThat(updated.name()).isEqualTo("Efectivo Editado");
        assertThat(updated.initialBalance()).isEqualByComparingTo("45000.75");
        assertThat(updated.balance()).isEqualByComparingTo("45000.75");
        assertThat(updated.currency()).isEqualTo(Currency.COP);

        HttpResponse<String> patchOnlyIgnored = patchJson(
                userA.accessToken(),
                created.id(),
                """
                {"initialBalance":0.00,"currency":"EUR"}
                """);
        assertThat(patchOnlyIgnored.statusCode()).isEqualTo(200);

        Account persisted = accountRepository.findByIdAndUserId(created.id(), userA.userId()).orElseThrow();
        assertThat(persisted.getInitialBalance()).isEqualByComparingTo("45000.75");
        assertThat(persisted.getCurrency()).isEqualTo(Currency.COP);
    }

    @Test
    void twoUsersCannotEditEachOthersAccountAndReturns404IdenticalToMissing() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        AccountResponse accountA = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Cuenta de Uno","type":"CASH","initialBalance":30000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(accountA).isNotNull();

        HttpResponse<String> editForeign = patchJson(
                userB.accessToken(),
                accountA.id(),
                """
                {"name":"Secuestrada","type":"BANK"}
                """);
        HttpResponse<String> editMissing = patchJson(
                userB.accessToken(),
                999999L,
                """
                {"name":"Inexistente","type":"BANK"}
                """);

        assertThat(editForeign.statusCode()).isEqualTo(404);
        assertThat(editMissing.statusCode()).isEqualTo(404);
        ApiErrorResponse foreignError = objectMapper.readValue(editForeign.body(), ApiErrorResponse.class);
        ApiErrorResponse missingError = objectMapper.readValue(editMissing.body(), ApiErrorResponse.class);
        assertThat(foreignError.code()).isEqualTo(missingError.code()).isEqualTo("NOT_FOUND");
        assertThat(foreignError.message()).isEqualTo(missingError.message());

        Account intact = accountRepository.findByIdAndUserId(accountA.id(), userA.userId()).orElseThrow();
        assertThat(intact.getName()).isEqualTo("Cuenta de Uno");
        assertThat(intact.getType()).isEqualTo(AccountType.CASH);

        HttpRequest unauthenticatedPatch = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/accounts/" + accountA.id()))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString("{\"name\":\"Sin Token\"}"))
                .build();
        HttpResponse<String> unauthenticatedResponse =
                httpClient.send(unauthenticatedPatch, HttpResponse.BodyHandlers.ofString());
        assertThat(unauthenticatedResponse.statusCode()).isEqualTo(401);
        ApiErrorResponse unauthorizedError =
                objectMapper.readValue(unauthenticatedResponse.body(), ApiErrorResponse.class);
        assertThat(unauthorizedError.code()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void deletesAccountWithoutTransactionsAndReassignsDefaultToOldestActive() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        AccountResponse first = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Primera","type":"CASH","initialBalance":10000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse second = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Segunda","type":"BANK","initialBalance":20000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse third = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Tercera","type":"DIGITAL_WALLET","initialBalance":30000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();
        assertThat(third).isNotNull();
        assertThat(first.isDefault()).isTrue();

        ResponseEntity<Void> deleteFirst = restTemplate.exchange(
                "/api/v1/accounts/" + first.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                Void.class);
        assertThat(deleteFirst.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(accountRepository.findByIdAndUserId(first.id(), userA.userId())).isEmpty();

        // La cuenta activa más antigua (Segunda) pasa a ser la predeterminada.
        Account reassigned = accountRepository.findByIdAndUserId(second.id(), userA.userId()).orElseThrow();
        assertThat(reassigned.isDefault()).isTrue();
        Account stillNotDefault = accountRepository.findByIdAndUserId(third.id(), userA.userId()).orElseThrow();
        assertThat(stillNotDefault.isDefault()).isFalse();

        assertThat(restTemplate.exchange(
                        "/api/v1/accounts/" + second.id(),
                        HttpMethod.DELETE,
                        new HttpEntity<>(bearerHeaders(userA)),
                        Void.class)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);
        assertThat(restTemplate.exchange(
                        "/api/v1/accounts/" + third.id(),
                        HttpMethod.DELETE,
                        new HttpEntity<>(bearerHeaders(userA)),
                        Void.class)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        assertThat(accountRepository.findAllByUserId(userA.userId())).isEmpty();
    }

    @Test
    void archivesAccountWithTransactionsPreservesHistoryExcludesFromTotalAndReassignsDefault() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        AccountResponse first = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":100000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse second = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Banco","type":"BANK","initialBalance":50000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(first).isNotNull();
        assertThat(second).isNotNull();

        jdbcTemplate.update(
                """
                INSERT INTO transactions (user_id, account_id, amount, currency, occurred_on)
                VALUES (?, ?, ?, 'COP', '2026-12-01')
                """,
                userA.userId(),
                first.id(),
                new BigDecimal("15000.00"));

        AccountsListResponse beforeList = getAccounts(userA.accessToken(), "/api/v1/accounts").getBody();
        assertThat(beforeList).isNotNull();
        assertThat(beforeList.accounts()).hasSize(2);
        assertThat(beforeList.accounts().get(0).hasTransactions()).isTrue();
        assertThat(beforeList.accounts().get(1).hasTransactions()).isFalse();

        ResponseEntity<DeleteAccountResponse> archiveResponse = restTemplate.exchange(
                "/api/v1/accounts/" + first.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                DeleteAccountResponse.class);
        assertThat(archiveResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(archiveResponse.getBody()).isNotNull();
        assertThat(archiveResponse.getBody().archived()).isTrue();

        Account archivedEntity = accountRepository.findByIdAndUserId(first.id(), userA.userId()).orElseThrow();
        assertThat(archivedEntity.isArchived()).isTrue();
        assertThat(archivedEntity.isDefault()).isFalse();

        Account reassigned = accountRepository.findByIdAndUserId(second.id(), userA.userId()).orElseThrow();
        assertThat(reassigned.isDefault()).isTrue();

        Integer txCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE user_id = ? AND account_id = ?",
                Integer.class,
                userA.userId(),
                first.id());
        assertThat(txCount).isEqualTo(1);

        AccountsListResponse afterList = getAccounts(userA.accessToken(), "/api/v1/accounts").getBody();
        assertThat(afterList).isNotNull();
        assertThat(afterList.accounts()).extracting(AccountWithBalanceResponse::name).containsExactly("Banco");
        assertThat(afterList.summary().totalBalance()).isEqualByComparingTo("50000.00");

        // Fuera de alcance: eliminar una cuenta ya archivada no la borra físicamente.
        ResponseEntity<DeleteAccountResponse> deleteArchivedAgain = restTemplate.exchange(
                "/api/v1/accounts/" + first.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                DeleteAccountResponse.class);
        assertThat(deleteArchivedAgain.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(deleteArchivedAgain.getBody()).isNotNull();
        assertThat(deleteArchivedAgain.getBody().archived()).isTrue();
        assertThat(accountRepository.findByIdAndUserId(first.id(), userA.userId())).isPresent();
    }

    @Test
    void unarchivesAccountRestoresBalanceAndRejectsNameCollisionWith409() {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        AccountResponse account = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":80000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(account).isNotNull();

        jdbcTemplate.update(
                """
                INSERT INTO transactions (user_id, account_id, amount, currency, occurred_on)
                VALUES (?, ?, ?, 'COP', '2026-12-01')
                """,
                userA.userId(),
                account.id(),
                new BigDecimal("5000.00"));

        ResponseEntity<DeleteAccountResponse> archived = restTemplate.exchange(
                "/api/v1/accounts/" + account.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA)),
                DeleteAccountResponse.class);
        assertThat(archived.getStatusCode()).isEqualTo(HttpStatus.OK);

        // Crear nueva cuenta con mismo nombre (ignorando mayúsculas) bloquea restaurar con 409.
        AccountResponse conflicting = postJson(
                        userA.accessToken(),
                        """
                        {"name":"efectivo","type":"BANK","initialBalance":10000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(conflicting).isNotNull();

        ResponseEntity<ApiErrorResponse> conflictResponse = restTemplate.exchange(
                "/api/v1/accounts/" + account.id() + "/unarchive",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA)),
                ApiErrorResponse.class);
        assertThat(conflictResponse.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflictResponse.getBody()).isNotNull();
        assertThat(conflictResponse.getBody().code()).isEqualTo("ACCOUNT_NAME_ALREADY_EXISTS");

        // Al eliminar la cuenta en conflicto (sin movimientos), restaurar la original vuelve a activarla.
        assertThat(restTemplate.exchange(
                        "/api/v1/accounts/" + conflicting.id(),
                        HttpMethod.DELETE,
                        new HttpEntity<>(bearerHeaders(userA)),
                        Void.class)
                .getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<AccountWithBalanceResponse> restored = restTemplate.exchange(
                "/api/v1/accounts/" + account.id() + "/unarchive",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA)),
                AccountWithBalanceResponse.class);
        assertThat(restored.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(restored.getBody()).isNotNull();
        assertThat(restored.getBody().archived()).isFalse();
        assertThat(restored.getBody().isDefault()).isTrue();
        assertThat(restored.getBody().hasTransactions()).isTrue();

        AccountsListResponse activeList = getAccounts(userA.accessToken(), "/api/v1/accounts").getBody();
        assertThat(activeList).isNotNull();
        assertThat(activeList.accounts()).extracting(AccountWithBalanceResponse::name).containsExactly("Efectivo");
        assertThat(activeList.summary().totalBalance()).isEqualByComparingTo("75000.00");
    }

    @Test
    void twoUsersCannotDeleteOrUnarchiveEachOthersAccountAndReturns404() {
        TestUserSession userA = createAuthenticatedUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        TestUserSession userB = createAuthenticatedUser("Usuario Dos", "dos@mail.com", "ClaveDos123");

        AccountResponse accountA = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Cuenta Uno","type":"CASH","initialBalance":40000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(accountA).isNotNull();

        ResponseEntity<ApiErrorResponse> deleteForeign = restTemplate.exchange(
                "/api/v1/accounts/" + accountA.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);
        ResponseEntity<ApiErrorResponse> deleteMissing = restTemplate.exchange(
                "/api/v1/accounts/999999",
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);

        assertThat(deleteForeign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(deleteMissing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(deleteForeign.getBody()).isNotNull();
        assertThat(deleteMissing.getBody()).isNotNull();
        assertThat(deleteForeign.getBody().code()).isEqualTo(deleteMissing.getBody().code()).isEqualTo("NOT_FOUND");
        assertThat(deleteForeign.getBody().message()).isEqualTo(deleteMissing.getBody().message());

        ResponseEntity<ApiErrorResponse> unarchiveForeign = restTemplate.exchange(
                "/api/v1/accounts/" + accountA.id() + "/unarchive",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);
        ResponseEntity<ApiErrorResponse> unarchiveMissing = restTemplate.exchange(
                "/api/v1/accounts/999999/unarchive",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userB)),
                ApiErrorResponse.class);

        assertThat(unarchiveForeign.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unarchiveMissing.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(unarchiveForeign.getBody()).isNotNull();
        assertThat(unarchiveMissing.getBody()).isNotNull();
        assertThat(unarchiveForeign.getBody().code())
                .isEqualTo(unarchiveMissing.getBody().code())
                .isEqualTo("NOT_FOUND");
        assertThat(unarchiveForeign.getBody().message()).isEqualTo(unarchiveMissing.getBody().message());

        assertThat(accountRepository.findByIdAndUserId(accountA.id(), userA.userId())).isPresent();

        assertThat(restTemplate.exchange(
                        "/api/v1/accounts/" + accountA.id(),
                        HttpMethod.DELETE,
                        HttpEntity.EMPTY,
                        ApiErrorResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(restTemplate.postForEntity(
                        "/api/v1/accounts/" + accountA.id() + "/unarchive",
                        HttpEntity.EMPTY,
                        ApiErrorResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void setsDefaultAccountEnsuringOnlyOneDefaultPerUserAndRejectsArchived() {
        TestUserSession userA = createAuthenticatedUser("Ana Default", "ana.default@mail.com", "ClaveSegura123");

        AccountResponse cash = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo","type":"CASH","initialBalance":50000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse nequi = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Nequi","type":"DIGITAL_WALLET","initialBalance":120000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse archivedBank = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Banco Viejo","type":"BANK","initialBalance":10000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(cash).isNotNull();
        assertThat(nequi).isNotNull();
        assertThat(archivedBank).isNotNull();
        assertThat(cash.isDefault()).isTrue();
        assertThat(nequi.isDefault()).isFalse();

        // Crear movimiento en Banco Viejo para que DELETE lo archive
        jdbcTemplate.update(
                """
                INSERT INTO transactions (user_id, account_id, amount, currency, occurred_on)
                VALUES (?, ?, ?, 'COP', '2026-12-01')
                """,
                userA.userId(),
                archivedBank.id(),
                new BigDecimal("1000.00"));
        ResponseEntity<DeleteAccountResponse> archiveResp = restTemplate.exchange(
                "/api/v1/accounts/" + archivedBank.id(),
                HttpMethod.DELETE,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                DeleteAccountResponse.class);
        assertThat(archiveResp.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(archiveResp.getBody()).isNotNull();
        assertThat(archiveResp.getBody().archived()).isTrue();

        ResponseEntity<AccountWithBalanceResponse> setDefaultResponse = restTemplate.exchange(
                "/api/v1/accounts/" + nequi.id() + "/default",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                AccountWithBalanceResponse.class);
        assertThat(setDefaultResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(setDefaultResponse.getBody()).isNotNull();
        assertThat(setDefaultResponse.getBody().id()).isEqualTo(nequi.id());
        assertThat(setDefaultResponse.getBody().isDefault()).isTrue();

        ResponseEntity<AccountWithBalanceResponse> idempotentResponse = restTemplate.exchange(
                "/api/v1/accounts/" + nequi.id() + "/default",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                AccountWithBalanceResponse.class);
        assertThat(idempotentResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(idempotentResponse.getBody()).isNotNull();
        assertThat(idempotentResponse.getBody().isDefault()).isTrue();

        AccountsListResponse activeList = getAccounts(userA.accessToken(), "/api/v1/accounts").getBody();
        assertThat(activeList).isNotNull();
        assertThat(activeList.accounts())
                .filteredOn(AccountWithBalanceResponse::isDefault)
                .extracting(AccountWithBalanceResponse::id)
                .containsExactly(nequi.id());
        assertThat(accountRepository.findAllByUserId(userA.userId()))
                .filteredOn(Account::isDefault)
                .extracting(Account::getId)
                .containsExactly(nequi.id());

        ResponseEntity<ApiErrorResponse> archivedDefaultAttempt = restTemplate.exchange(
                "/api/v1/accounts/" + archivedBank.id() + "/default",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userA.accessToken())),
                ApiErrorResponse.class);
        assertThat(archivedDefaultAttempt.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(archivedDefaultAttempt.getBody()).isNotNull();
        assertThat(archivedDefaultAttempt.getBody().code()).isEqualTo("ACCOUNT_ARCHIVED");
        assertThat(accountRepository.findAllByUserId(userA.userId()))
                .filteredOn(Account::isDefault)
                .extracting(Account::getId)
                .containsExactly(nequi.id());
    }

    @Test
    void twoUsersCannotSetDefaultOnForeignAccountAndReturns404() {
        TestUserSession userA = createAuthenticatedUser("Ana Prop", "ana.prop@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Beto Intruso", "beto.intruso@mail.com", "ClaveSegura123");

        AccountResponse firstA = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Efectivo A","type":"CASH","initialBalance":10000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        AccountResponse secondA = postJson(
                        userA.accessToken(),
                        """
                        {"name":"Nequi A","type":"DIGITAL_WALLET","initialBalance":20000.00}
                        """,
                        AccountResponse.class)
                .getBody();
        assertThat(firstA).isNotNull();
        assertThat(secondA).isNotNull();

        ResponseEntity<ApiErrorResponse> foreignAttempt = restTemplate.exchange(
                "/api/v1/accounts/" + secondA.id() + "/default",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userB.accessToken())),
                ApiErrorResponse.class);
        ResponseEntity<ApiErrorResponse> missingAttempt = restTemplate.exchange(
                "/api/v1/accounts/999999/default",
                HttpMethod.POST,
                new HttpEntity<>(bearerHeaders(userB.accessToken())),
                ApiErrorResponse.class);

        assertThat(foreignAttempt.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingAttempt.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignAttempt.getBody()).isNotNull();
        assertThat(missingAttempt.getBody()).isNotNull();
        assertThat(foreignAttempt.getBody().code())
                .isEqualTo(missingAttempt.getBody().code())
                .isEqualTo("NOT_FOUND");
        assertThat(foreignAttempt.getBody().message()).isEqualTo(missingAttempt.getBody().message());

        assertThat(accountRepository.findByIdAndUserId(firstA.id(), userA.userId()).orElseThrow().isDefault())
                .isTrue();
        assertThat(accountRepository.findByIdAndUserId(secondA.id(), userA.userId()).orElseThrow().isDefault())
                .isFalse();

        assertThat(restTemplate.postForEntity(
                        "/api/v1/accounts/" + secondA.id() + "/default",
                        HttpEntity.EMPTY,
                        ApiErrorResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @Disabled("Se habilita en HU-5.1 al agregar to_account_id en transactions")
    void archivesAccountThatOnlyHasIncomingTransfers() {
        // Preparada para HU-5.1: verificar que una cuenta destino de transferencia también se archiva al eliminar.
    }

    private HttpResponse<String> patchJson(String accessToken, Long accountId, String jsonBody) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/accounts/" + accountId))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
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
