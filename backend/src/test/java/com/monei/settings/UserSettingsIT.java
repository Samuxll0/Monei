package com.monei.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.accounts.AccountType;
import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.CreateAccountRequest;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.LoginRequest;
import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.RegisterRequest;
import com.monei.auth.dto.RegisterResponse;
import com.monei.auth.dto.VerifyEmailRequest;
import com.monei.common.Currency;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.mail.EmailMessage;
import com.monei.common.mail.EmailSender;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.common.validation.DnsMxResolver;
import com.monei.common.validation.MxLookupResult;
import com.monei.settings.dto.UserSettingsResponse;
import com.monei.users.User;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@Import(UserSettingsIT.TestSupportConfig.class)
class UserSettingsIT extends AbstractTwoUserIntegrationTest {

    private static final Pattern TOKEN_URL_PATTERN = Pattern.compile("token=([^\\s\"<]+)");

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserSettingsRepository userSettingsRepository;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private FakeEmailSender fakeEmailSender;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeEach
    void setUp() {
        cleanUsersAndAuthTables();
        rateLimiter.clear();
        fakeEmailSender.reset();
    }

    @AfterEach
    void tearDown() {
        cleanUsersAndAuthTables();
        rateLimiter.clear();
        fakeEmailSender.reset();
    }

    @Test
    void verifiedUserGetsDefaultSettingsInSameTransaction() {
        HttpHeaders registerHeaders = new HttpHeaders();
        registerHeaders.set("X-Forwarded-For", "198.51.100.81");
        ResponseEntity<RegisterResponse> registerResponse = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new HttpEntity<>(new RegisterRequest("Ana Gómez", "ana.settings@mail.com", "ClaveSegura123"),
                        registerHeaders),
                RegisterResponse.class);
        assertThat(registerResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages()).hasSize(1));
        String token = extractToken(fakeEmailSender.getSentMessages().getFirst().textBody());

        ResponseEntity<MessageResponse> verifyResponse = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                MessageResponse.class);
        assertThat(verifyResponse.getStatusCode()).isEqualTo(HttpStatus.OK);

        User verifiedUser = userRepository.findByEmail("ana.settings@mail.com").orElseThrow();
        UserSettings persisted = userSettingsRepository.findByUserId(verifiedUser.getId()).orElseThrow();
        assertThat(persisted.getMainCurrency()).isEqualTo(Currency.COP);
        assertThat(persisted.getDateFormat()).isEqualTo("DD/MM/YYYY");
        assertThat(persisted.getMonthStartDay()).isEqualTo(1);
        assertThat(persisted.getTheme()).isEqualTo(ThemeOption.SYSTEM);
        assertThat(persisted.isOnboardingCompleted()).isFalse();
        assertThat(persisted.isTutorialCompleted()).isFalse();

        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana.settings@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        assertThat(loginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResponse.getBody()).isNotNull();

        ResponseEntity<UserSettingsResponse> getResponse = getSettings(loginResponse.getBody().accessToken());
        assertThat(getResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(getResponse.getBody()).isNotNull();
        assertThat(getResponse.getBody().mainCurrency()).isEqualTo(Currency.COP);
        assertThat(getResponse.getBody().dateFormat()).isEqualTo("DD/MM/YYYY");
        assertThat(getResponse.getBody().monthStartDay()).isEqualTo(1);
        assertThat(getResponse.getBody().theme()).isEqualTo(ThemeOption.SYSTEM);
        assertThat(getResponse.getBody().onboardingCompleted()).isFalse();
        assertThat(getResponse.getBody().tutorialCompleted()).isFalse();
    }

    @Test
    void updatesMainCurrencyAndPersistsAcrossLogoutAndRelogin() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpResponse<String> usdResponse = patchSettings(userA.accessToken(), "{\"mainCurrency\":\"USD\"}");
        assertThat(usdResponse.statusCode()).isEqualTo(200);
        UserSettingsResponse usdBody = objectMapper.readValue(usdResponse.body(), UserSettingsResponse.class);
        assertThat(usdBody.mainCurrency()).isEqualTo(Currency.USD);

        HttpResponse<String> eurResponse = patchSettings(userA.accessToken(), "{\"mainCurrency\":\"EUR\"}");
        assertThat(eurResponse.statusCode()).isEqualTo(200);
        UserSettingsResponse eurBody = objectMapper.readValue(eurResponse.body(), UserSettingsResponse.class);
        assertThat(eurBody.mainCurrency()).isEqualTo(Currency.EUR);

        ResponseEntity<Void> logoutResponse = restTemplate.postForEntity("/api/v1/auth/logout", null, Void.class);
        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<AccessTokenResponse> reloginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        assertThat(reloginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reloginResponse.getBody()).isNotNull();

        ResponseEntity<UserSettingsResponse> afterRelogin = getSettings(reloginResponse.getBody().accessToken());
        assertThat(afterRelogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterRelogin.getBody()).isNotNull();
        assertThat(afterRelogin.getBody().mainCurrency()).isEqualTo(Currency.EUR);
    }

    @Test
    void rejectsUnsupportedOrInvalidCurrencyCodes() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String payload : List.of(
                "{\"mainCurrency\":\"GBP\"}",
                "{\"mainCurrency\":\"\"}",
                "{\"mainCurrency\":\"   \"}",
                "{\"mainCurrency\":\"usd\"}")) {
            HttpResponse<String> response = patchSettings(userA.accessToken(), payload);
            assertThat(response.statusCode()).isEqualTo(400);
            ApiErrorResponse error = objectMapper.readValue(response.body(), ApiErrorResponse.class);
            assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
            assertThat(error.details()).isNotEmpty();
        }

        ResponseEntity<UserSettingsResponse> current = getSettings(userA.accessToken());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody()).isNotNull();
        assertThat(current.getBody().mainCurrency()).isEqualTo(Currency.COP);
    }

    @Test
    void autoCreatesDefaultSettingsForActiveUserWithoutRow() {
        TestUserSession legacyUser = createAuthenticatedUser("Usuario Antiguo", "legacy@mail.com", "ClaveSegura123");
        jdbcTemplate.update("DELETE FROM user_settings WHERE user_id = ?", legacyUser.userId());
        assertThat(userSettingsRepository.findByUserId(legacyUser.userId())).isEmpty();

        ResponseEntity<UserSettingsResponse> response = getSettings(legacyUser.accessToken());
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().mainCurrency()).isEqualTo(Currency.COP);

        UserSettings created = userSettingsRepository.findByUserId(legacyUser.userId()).orElseThrow();
        assertThat(created.getMainCurrency()).isEqualTo(Currency.COP);
    }

    @Test
    void isolatesSettingsBetweenTwoUsersAndRequiresAuthentication() throws Exception {
        assertThat(restTemplate.getForEntity("/api/v1/settings", ApiErrorResponse.class).getStatusCode())
                .isEqualTo(HttpStatus.UNAUTHORIZED);

        HttpResponse<String> unauthPatch = patchSettingsWithoutToken("{\"mainCurrency\":\"USD\"}");
        assertThat(unauthPatch.statusCode()).isEqualTo(401);

        TestUserSession userA = createAuthenticatedUser("Usuario A", "usera@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Usuario B", "userb@mail.com", "ClaveSegura123");

        HttpResponse<String> updateA = patchSettings(userA.accessToken(), "{\"mainCurrency\":\"EUR\"}");
        assertThat(updateA.statusCode()).isEqualTo(200);

        ResponseEntity<UserSettingsResponse> readB = getSettings(userB.accessToken());
        assertThat(readB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readB.getBody()).isNotNull();
        assertThat(readB.getBody().mainCurrency()).isEqualTo(Currency.COP);

        HttpResponse<String> updateB = patchSettings(userB.accessToken(), "{\"mainCurrency\":\"USD\"}");
        assertThat(updateB.statusCode()).isEqualTo(200);

        ResponseEntity<UserSettingsResponse> readA = getSettings(userA.accessToken());
        assertThat(readA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readA.getBody()).isNotNull();
        assertThat(readA.getBody().mainCurrency()).isEqualTo(Currency.EUR);
    }

    @Test
    void newAccountDefaultsToUserMainCurrency() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpResponse<String> updateSettings = patchSettings(userA.accessToken(), "{\"mainCurrency\":\"USD\"}");
        assertThat(updateSettings.statusCode()).isEqualTo(200);

        ResponseEntity<AccountResponse> accountResponse = restTemplate.postForEntity(
                "/api/v1/accounts",
                new HttpEntity<>(
                        new CreateAccountRequest("Ahorros USD", AccountType.BANK, new BigDecimal("100.00"), null),
                        bearerHeaders(userA)),
                AccountResponse.class);

        assertThat(accountResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(accountResponse.getBody()).isNotNull();
        assertThat(accountResponse.getBody().currency()).isEqualTo(Currency.USD);
    }

    @Test
    void updatesDateFormatAndMonthStartDayAndPersistsAcrossRelogin() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpResponse<String> patchResponse = patchSettings(
                userA.accessToken(),
                "{\"dateFormat\":\"MM/DD/YYYY\",\"monthStartDay\":15}");
        assertThat(patchResponse.statusCode()).isEqualTo(200);
        UserSettingsResponse updated = objectMapper.readValue(patchResponse.body(), UserSettingsResponse.class);
        assertThat(updated.dateFormat()).isEqualTo("MM/DD/YYYY");
        assertThat(updated.monthStartDay()).isEqualTo(15);

        HttpResponse<String> patchDay28 = patchSettings(
                userA.accessToken(),
                "{\"dateFormat\":\"YYYY-MM-DD\",\"monthStartDay\":28}");
        assertThat(patchDay28.statusCode()).isEqualTo(200);

        ResponseEntity<Void> logoutResponse = restTemplate.postForEntity("/api/v1/auth/logout", null, Void.class);
        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<AccessTokenResponse> reloginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        assertThat(reloginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reloginResponse.getBody()).isNotNull();

        ResponseEntity<UserSettingsResponse> afterRelogin = getSettings(reloginResponse.getBody().accessToken());
        assertThat(afterRelogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterRelogin.getBody()).isNotNull();
        assertThat(afterRelogin.getBody().dateFormat()).isEqualTo("YYYY-MM-DD");
        assertThat(afterRelogin.getBody().monthStartDay()).isEqualTo(28);
    }

    @Test
    void rejectsInvalidDateFormatAndOutOfRangeMonthStartDays() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String payload : List.of(
                "{\"dateFormat\":\"DD-MM-YYYY\"}",
                "{\"dateFormat\":\"\"}",
                "{\"dateFormat\":\"dd/mm/yyyy\"}",
                "{\"monthStartDay\":0}",
                "{\"monthStartDay\":-1}",
                "{\"monthStartDay\":29}",
                "{\"monthStartDay\":31}")) {
            HttpResponse<String> response = patchSettings(userA.accessToken(), payload);
            assertThat(response.statusCode()).isEqualTo(400);
            ApiErrorResponse error = objectMapper.readValue(response.body(), ApiErrorResponse.class);
            assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
            assertThat(error.details()).isNotEmpty();
        }

        ResponseEntity<UserSettingsResponse> current = getSettings(userA.accessToken());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody()).isNotNull();
        assertThat(current.getBody().dateFormat()).isEqualTo("DD/MM/YYYY");
        assertThat(current.getBody().monthStartDay()).isEqualTo(1);
    }

    @Test
    void isolatesDateFormatAndMonthStartDayBetweenTwoUsers() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Usuario A", "usera@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Usuario B", "userb@mail.com", "ClaveSegura123");

        HttpResponse<String> updateA = patchSettings(
                userA.accessToken(),
                "{\"dateFormat\":\"YYYY-MM-DD\",\"monthStartDay\":15}");
        assertThat(updateA.statusCode()).isEqualTo(200);

        ResponseEntity<UserSettingsResponse> readB = getSettings(userB.accessToken());
        assertThat(readB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readB.getBody()).isNotNull();
        assertThat(readB.getBody().dateFormat()).isEqualTo("DD/MM/YYYY");
        assertThat(readB.getBody().monthStartDay()).isEqualTo(1);
    }

    @Test
    void updatesThemeAndPersistsAcrossLogoutAndRelogin() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpResponse<String> lightResponse = patchSettings(userA.accessToken(), "{\"theme\":\"LIGHT\"}");
        assertThat(lightResponse.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readValue(lightResponse.body(), UserSettingsResponse.class).theme())
                .isEqualTo(ThemeOption.LIGHT);

        HttpResponse<String> darkResponse = patchSettings(userA.accessToken(), "{\"theme\":\"DARK\"}");
        assertThat(darkResponse.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readValue(darkResponse.body(), UserSettingsResponse.class).theme())
                .isEqualTo(ThemeOption.DARK);

        ResponseEntity<Void> logoutResponse = restTemplate.postForEntity("/api/v1/auth/logout", null, Void.class);
        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<AccessTokenResponse> reloginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        assertThat(reloginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reloginResponse.getBody()).isNotNull();

        ResponseEntity<UserSettingsResponse> afterRelogin = getSettings(reloginResponse.getBody().accessToken());
        assertThat(afterRelogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterRelogin.getBody()).isNotNull();
        assertThat(afterRelogin.getBody().theme()).isEqualTo(ThemeOption.DARK);

        HttpResponse<String> systemResponse = patchSettings(
                reloginResponse.getBody().accessToken(),
                "{\"theme\":\"SYSTEM\"}");
        assertThat(systemResponse.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readValue(systemResponse.body(), UserSettingsResponse.class).theme())
                .isEqualTo(ThemeOption.SYSTEM);
    }

    @Test
    void rejectsInvalidThemeValues() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        for (String payload : List.of(
                "{\"theme\":\"AUTO\"}",
                "{\"theme\":\"\"}",
                "{\"theme\":\"   \"}",
                "{\"theme\":\"dark\"}")) {
            HttpResponse<String> response = patchSettings(userA.accessToken(), payload);
            assertThat(response.statusCode()).isEqualTo(400);
            ApiErrorResponse error = objectMapper.readValue(response.body(), ApiErrorResponse.class);
            assertThat(error.code()).isEqualTo("VALIDATION_ERROR");
            assertThat(error.details()).isNotEmpty();
        }

        ResponseEntity<UserSettingsResponse> current = getSettings(userA.accessToken());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody()).isNotNull();
        assertThat(current.getBody().theme()).isEqualTo(ThemeOption.SYSTEM);
    }

    @Test
    void isolatesThemeBetweenTwoUsers() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Usuario A", "usera@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Usuario B", "userb@mail.com", "ClaveSegura123");

        HttpResponse<String> updateA = patchSettings(userA.accessToken(), "{\"theme\":\"DARK\"}");
        assertThat(updateA.statusCode()).isEqualTo(200);

        ResponseEntity<UserSettingsResponse> readB = getSettings(userB.accessToken());
        assertThat(readB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readB.getBody()).isNotNull();
        assertThat(readB.getBody().theme()).isEqualTo(ThemeOption.SYSTEM);

        HttpResponse<String> updateB = patchSettings(userB.accessToken(), "{\"theme\":\"LIGHT\"}");
        assertThat(updateB.statusCode()).isEqualTo(200);

        ResponseEntity<UserSettingsResponse> readA = getSettings(userA.accessToken());
        assertThat(readA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readA.getBody()).isNotNull();
        assertThat(readA.getBody().theme()).isEqualTo(ThemeOption.DARK);
    }

    @Test
    void updatesTutorialCompletedAndPersistsAcrossLogoutAndRelogin() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<UserSettingsResponse> initial = getSettings(userA.accessToken());
        assertThat(initial.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(initial.getBody()).isNotNull();
        assertThat(initial.getBody().tutorialCompleted()).isFalse();

        HttpResponse<String> patchTutorial = patchSettings(userA.accessToken(), "{\"tutorialCompleted\":true}");
        assertThat(patchTutorial.statusCode()).isEqualTo(200);
        UserSettingsResponse updated = objectMapper.readValue(patchTutorial.body(), UserSettingsResponse.class);
        assertThat(updated.tutorialCompleted()).isTrue();

        HttpResponse<String> patchOther = patchSettings(userA.accessToken(), "{\"theme\":\"DARK\"}");
        assertThat(patchOther.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readValue(patchOther.body(), UserSettingsResponse.class).tutorialCompleted())
                .isTrue();

        ResponseEntity<Void> logoutResponse = restTemplate.postForEntity("/api/v1/auth/logout", null, Void.class);
        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<AccessTokenResponse> reloginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        assertThat(reloginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reloginResponse.getBody()).isNotNull();

        ResponseEntity<UserSettingsResponse> afterRelogin = getSettings(reloginResponse.getBody().accessToken());
        assertThat(afterRelogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterRelogin.getBody()).isNotNull();
        assertThat(afterRelogin.getBody().tutorialCompleted()).isTrue();
    }

    @Test
    void isolatesTutorialCompletedBetweenTwoUsers() throws Exception {
        HttpResponse<String> unauthPatch = patchSettingsWithoutToken("{\"tutorialCompleted\":true}");
        assertThat(unauthPatch.statusCode()).isEqualTo(401);

        TestUserSession userA = createAuthenticatedUser("Usuario A", "usera@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Usuario B", "userb@mail.com", "ClaveSegura123");

        HttpResponse<String> updateA = patchSettings(userA.accessToken(), "{\"tutorialCompleted\":true}");
        assertThat(updateA.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readValue(updateA.body(), UserSettingsResponse.class).tutorialCompleted())
                .isTrue();

        ResponseEntity<UserSettingsResponse> readB = getSettings(userB.accessToken());
        assertThat(readB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readB.getBody()).isNotNull();
        assertThat(readB.getBody().tutorialCompleted()).isFalse();

        ResponseEntity<UserSettingsResponse> readA = getSettings(userA.accessToken());
        assertThat(readA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readA.getBody()).isNotNull();
        assertThat(readA.getBody().tutorialCompleted()).isTrue();
    }

    @Test
    void completesOnboardingWhenUserHasActiveAccountAndPersistsAcrossRelogin() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<AccountResponse> accountResponse = restTemplate.postForEntity(
                "/api/v1/accounts",
                new HttpEntity<>(
                        new CreateAccountRequest("Efectivo", AccountType.CASH, new BigDecimal("50000.00"), null),
                        bearerHeaders(userA)),
                AccountResponse.class);
        assertThat(accountResponse.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        HttpResponse<String> patchOnboarding = patchSettings(userA.accessToken(), "{\"onboardingCompleted\":true}");
        assertThat(patchOnboarding.statusCode()).isEqualTo(200);
        UserSettingsResponse updated = objectMapper.readValue(patchOnboarding.body(), UserSettingsResponse.class);
        assertThat(updated.onboardingCompleted()).isTrue();

        ResponseEntity<Void> logoutResponse = restTemplate.postForEntity("/api/v1/auth/logout", null, Void.class);
        assertThat(logoutResponse.getStatusCode()).isEqualTo(HttpStatus.NO_CONTENT);

        ResponseEntity<AccessTokenResponse> reloginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest("ana@mail.com", "ClaveSegura123"),
                AccessTokenResponse.class);
        assertThat(reloginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(reloginResponse.getBody()).isNotNull();

        ResponseEntity<UserSettingsResponse> afterRelogin = getSettings(reloginResponse.getBody().accessToken());
        assertThat(afterRelogin.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(afterRelogin.getBody()).isNotNull();
        assertThat(afterRelogin.getBody().onboardingCompleted()).isTrue();
    }

    @Test
    void rejectsCompletingOnboardingWithoutActiveAccounts() throws Exception {
        TestUserSession userA = createAuthenticatedUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        HttpResponse<String> patchOnboarding = patchSettings(userA.accessToken(), "{\"onboardingCompleted\":true}");
        assertThat(patchOnboarding.statusCode()).isEqualTo(409);
        ApiErrorResponse error = objectMapper.readValue(patchOnboarding.body(), ApiErrorResponse.class);
        assertThat(error.code()).isEqualTo("ONBOARDING_REQUIRES_ACCOUNT");

        ResponseEntity<UserSettingsResponse> current = getSettings(userA.accessToken());
        assertThat(current.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(current.getBody()).isNotNull();
        assertThat(current.getBody().onboardingCompleted()).isFalse();
    }

    @Test
    void isolatesOnboardingCompletedBetweenTwoUsers() throws Exception {
        HttpResponse<String> unauthPatch = patchSettingsWithoutToken("{\"onboardingCompleted\":true}");
        assertThat(unauthPatch.statusCode()).isEqualTo(401);

        TestUserSession userA = createAuthenticatedUser("Usuario A", "usera@mail.com", "ClaveSegura123");
        TestUserSession userB = createAuthenticatedUser("Usuario B", "userb@mail.com", "ClaveSegura123");

        ResponseEntity<AccountResponse> accountA = restTemplate.postForEntity(
                "/api/v1/accounts",
                new HttpEntity<>(
                        new CreateAccountRequest("Cuenta A", AccountType.BANK, new BigDecimal("10000.00"), null),
                        bearerHeaders(userA)),
                AccountResponse.class);
        assertThat(accountA.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        HttpResponse<String> updateA = patchSettings(userA.accessToken(), "{\"onboardingCompleted\":true}");
        assertThat(updateA.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readValue(updateA.body(), UserSettingsResponse.class).onboardingCompleted())
                .isTrue();

        HttpResponse<String> updateB = patchSettings(userB.accessToken(), "{\"onboardingCompleted\":true}");
        assertThat(updateB.statusCode()).isEqualTo(409);
        ApiErrorResponse errorB = objectMapper.readValue(updateB.body(), ApiErrorResponse.class);
        assertThat(errorB.code()).isEqualTo("ONBOARDING_REQUIRES_ACCOUNT");

        ResponseEntity<UserSettingsResponse> readB = getSettings(userB.accessToken());
        assertThat(readB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readB.getBody()).isNotNull();
        assertThat(readB.getBody().onboardingCompleted()).isFalse();

        ResponseEntity<UserSettingsResponse> readA = getSettings(userA.accessToken());
        assertThat(readA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(readA.getBody()).isNotNull();
        assertThat(readA.getBody().onboardingCompleted()).isTrue();
    }

    private ResponseEntity<UserSettingsResponse> getSettings(String accessToken) {
        return restTemplate.exchange(
                "/api/v1/settings",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                UserSettingsResponse.class);
    }

    private HttpResponse<String> patchSettings(String accessToken, String jsonBody) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/settings"))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> patchSettingsWithoutToken(String jsonBody) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/v1/settings"))
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .header(HttpHeaders.ACCEPT, "application/json")
                .method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private String extractToken(String textBody) {
        Matcher matcher = TOKEN_URL_PATTERN.matcher(textBody);
        assertThat(matcher.find()).isTrue();
        return URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
    }

    @TestConfiguration
    static class TestSupportConfig {

        @Bean
        @Primary
        FakeEmailSender fakeEmailSender() {
            return new FakeEmailSender();
        }

        @Bean
        @Primary
        DnsMxResolver dnsMxResolver() {
            return domain -> MxLookupResult.VALID;
        }
    }

    static class FakeEmailSender implements EmailSender {

        private final CopyOnWriteArrayList<EmailMessage> sentMessages = new CopyOnWriteArrayList<>();

        @Override
        public void send(EmailMessage message) {
            sentMessages.add(message);
        }

        List<EmailMessage> getSentMessages() {
            return new ArrayList<>(sentMessages);
        }

        void reset() {
            sentMessages.clear();
        }
    }
}
