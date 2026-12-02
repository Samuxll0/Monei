package com.monei.categories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import com.monei.AbstractTwoUserIntegrationTest;
import com.monei.auth.UserVerifiedEvent;
import com.monei.auth.dto.AccessTokenResponse;
import com.monei.auth.dto.LoginRequest;
import com.monei.auth.dto.MessageResponse;
import com.monei.auth.dto.RegisterRequest;
import com.monei.auth.dto.RegisterResponse;
import com.monei.auth.dto.VerifyEmailRequest;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiErrorResponse;
import com.monei.common.mail.EmailMessage;
import com.monei.common.mail.EmailSender;
import com.monei.common.ratelimit.RateLimiter;
import com.monei.common.validation.DnsMxResolver;
import com.monei.common.validation.MxLookupResult;
import com.monei.users.User;
import com.monei.users.UserStatus;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@Import(CategoryIT.TestSupportConfig.class)
class CategoryIT extends AbstractTwoUserIntegrationTest {

    private static final Pattern TOKEN_URL_PATTERN = Pattern.compile("token=([^\\s\"<]+)");

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private RateLimiter rateLimiter;

    @Autowired
    private FakeEmailSender fakeEmailSender;

    @MockitoSpyBean
    private CategorySeeder categorySeeder;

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
    void pendingUserHasNoCategoriesUntilEmailIsVerifiedAndThenGetsAllEightDefaults() {
        RegisterResponse registered = registerUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        assertThat(registered.status()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        assertThat(categoryRepository.findAllByUserId(registered.id())).isEmpty();

        String token = awaitSentTokenFor("ana@mail.com");
        ResponseEntity<MessageResponse> verified = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                MessageResponse.class);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);

        String accessToken = loginAndGetAccessToken("ana@mail.com", "ClaveSegura123");

        ResponseEntity<CategoryResponse[]> expensesResponse = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class);
        assertThat(expensesResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<CategoryResponse> expenses = Arrays.asList(expensesResponse.getBody());
        assertThat(expenses)
                .extracting(CategoryResponse::name)
                .containsExactlyInAnyOrder(
                        "Comida",
                        "Transporte",
                        "Vivienda",
                        "Salud",
                        "Entretenimiento",
                        "Otros");
        assertThat(expenses).allSatisfy(cat -> {
            assertThat(cat.type()).isEqualTo(CategoryType.EXPENSE);
            assertThat(cat.color()).matches("^#[0-9A-Fa-f]{6}$");
            assertThat(cat.icon()).isNotBlank();
            assertThat(cat.parentId()).isNull();
            assertThat(cat.isDefault()).isEqualTo("Otros".equals(cat.name()));
        });

        ResponseEntity<CategoryResponse[]> incomesResponse = restTemplate.exchange(
                "/api/v1/categories?type=INCOME",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class);
        assertThat(incomesResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<CategoryResponse> incomes = Arrays.asList(incomesResponse.getBody());
        assertThat(incomes)
                .extracting(CategoryResponse::name)
                .containsExactlyInAnyOrder("Salario", "Otros ingresos");
        assertThat(incomes).allSatisfy(cat -> {
            assertThat(cat.type()).isEqualTo(CategoryType.INCOME);
            assertThat(cat.color()).matches("^#[0-9A-Fa-f]{6}$");
            assertThat(cat.icon()).isNotBlank();
            assertThat(cat.parentId()).isNull();
            assertThat(cat.isDefault()).isEqualTo("Otros ingresos".equals(cat.name()));
        });

        ResponseEntity<CategoryResponse[]> allResponse = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class);
        assertThat(allResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(allResponse.getBody()).hasSize(8);

        ResponseEntity<ApiErrorResponse> invalidType = restTemplate.exchange(
                "/api/v1/categories?type=INVALID",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                ApiErrorResponse.class);
        assertThat(invalidType.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidType.getBody()).isNotNull();
        assertThat(invalidType.getBody().code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void rollsBackVerificationAndLeavesUserPendingWhenSeederFailsMidway() {
        RegisterResponse registered = registerUser("Ana Gómez", "ana@mail.com", "ClaveSegura123");
        String token = awaitSentTokenFor("ana@mail.com");

        doAnswer(invocation -> {
            UserVerifiedEvent event = invocation.getArgument(0);
            categoryRepository.save(new Category(
                    event.userId(),
                    "Parcial",
                    CategoryType.EXPENSE,
                    "#111111",
                    "utensils",
                    null,
                    false));
            throw new IllegalStateException("Fallo simulado al sembrar categorías");
        }).when(categorySeeder).onUserVerified(any(UserVerifiedEvent.class));

        ResponseEntity<ApiErrorResponse> verifyFailure = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                ApiErrorResponse.class);
        assertThat(verifyFailure.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);

        User persistedUser = userRepository.findById(registered.id()).orElseThrow();
        assertThat(persistedUser.getStatus()).isEqualTo(UserStatus.PENDING_VERIFICATION);
        assertThat(persistedUser.getEmailVerifiedAt()).isNull();
        assertThat(categoryRepository.findAllByUserId(registered.id())).isEmpty();

        Integer unusedTokens = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM email_verification_tokens WHERE user_id = ? AND used_at IS NULL",
                Integer.class,
                registered.id());
        assertThat(unusedTokens).isEqualTo(1);
    }

    @Test
    void twoVerifiedUsersReceiveIndependentCategorySetsAndCannotSeeEachOthers() {
        RegisterResponse userA = registerUser("Usuario Uno", "uno@mail.com", "ClaveUno123");
        String tokenA = awaitSentTokenFor("uno@mail.com");
        assertThat(restTemplate.postForEntity(
                        "/api/v1/auth/verify-email",
                        new VerifyEmailRequest(tokenA),
                        MessageResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        RegisterResponse userB = registerUser("Usuario Dos", "dos@mail.com", "ClaveDos123");
        String tokenB = awaitSentTokenFor("dos@mail.com");
        assertThat(restTemplate.postForEntity(
                        "/api/v1/auth/verify-email",
                        new VerifyEmailRequest(tokenB),
                        MessageResponse.class)
                .getStatusCode()).isEqualTo(HttpStatus.OK);

        List<Category> catsA = categoryRepository.findAllByUserId(userA.id());
        List<Category> catsB = categoryRepository.findAllByUserId(userB.id());
        assertThat(catsA).hasSize(8);
        assertThat(catsB).hasSize(8);
        assertThat(catsA).extracting(Category::getId).doesNotContainAnyElementsOf(
                catsB.stream().map(Category::getId).toList());

        categoryRepository.save(new Category(
                userA.id(),
                "Solo de Uno",
                CategoryType.EXPENSE,
                "#000000",
                "utensils",
                null,
                false));

        String accessTokenB = loginAndGetAccessToken("dos@mail.com", "ClaveDos123");
        ResponseEntity<CategoryResponse[]> listOfB = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessTokenB)),
                CategoryResponse[].class);
        assertThat(listOfB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(listOfB.getBody()).hasSize(8);
        assertThat(Arrays.asList(listOfB.getBody()))
                .extracting(CategoryResponse::name)
                .doesNotContain("Solo de Uno");

        ResponseEntity<ApiErrorResponse> unauthenticated =
                restTemplate.getForEntity("/api/v1/categories", ApiErrorResponse.class);
        assertThat(unauthenticated.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticated.getBody()).isNotNull();
        assertThat(unauthenticated.getBody().code()).isEqualTo("UNAUTHORIZED");
    }

    private RegisterResponse registerUser(String name, String email, String password) {
        ResponseEntity<RegisterResponse> response = restTemplate.postForEntity(
                "/api/v1/auth/register",
                new RegisterRequest(name, email, password),
                RegisterResponse.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(response.getBody()).isNotNull();
        return response.getBody();
    }

    private String awaitSentTokenFor(String email) {
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(fakeEmailSender.getSentMessages())
                        .anyMatch(msg -> email.equalsIgnoreCase(msg.to())));
        EmailMessage emailMessage = fakeEmailSender.getSentMessages().stream()
                .filter(msg -> email.equalsIgnoreCase(msg.to()))
                .reduce((first, second) -> second)
                .orElseThrow();
        Matcher matcher = TOKEN_URL_PATTERN.matcher(emailMessage.textBody());
        assertThat(matcher.find()).isTrue();
        return URLDecoder.decode(matcher.group(1), StandardCharsets.UTF_8);
    }

    private String loginAndGetAccessToken(String email, String password) {
        ResponseEntity<AccessTokenResponse> loginResponse = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new LoginRequest(email, password),
                AccessTokenResponse.class);
        assertThat(loginResponse.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(loginResponse.getBody()).isNotNull();
        return loginResponse.getBody().accessToken();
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
        DnsMxResolver stubDnsMxResolver() {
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
            return List.copyOf(sentMessages);
        }

        void reset() {
            sentMessages.clear();
        }
    }
}
