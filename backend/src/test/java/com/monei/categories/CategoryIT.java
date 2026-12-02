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
import com.monei.categories.dto.CreateCategoryRequest;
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

    @Test
    void createsCustomExpenseAndIncomeCategoriesAndListsThem() {
        String accessToken = registerVerifyAndLogin("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<CategoryResponse> expenseCreated = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("  Café  ", CategoryType.EXPENSE, "#d97706", "coffee"),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(expenseCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(expenseCreated.getBody()).isNotNull();
        assertThat(expenseCreated.getBody().name()).isEqualTo("Café");
        assertThat(expenseCreated.getBody().type()).isEqualTo(CategoryType.EXPENSE);
        assertThat(expenseCreated.getBody().color()).isEqualTo("#D97706");
        assertThat(expenseCreated.getBody().icon()).isEqualTo("coffee");
        assertThat(expenseCreated.getBody().parentId()).isNull();
        assertThat(expenseCreated.getBody().isDefault()).isFalse();

        ResponseEntity<CategoryResponse> incomeCreated = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Freelance", CategoryType.INCOME, "#16A34A", "briefcase"),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(incomeCreated.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(incomeCreated.getBody()).isNotNull();
        assertThat(incomeCreated.getBody().name()).isEqualTo("Freelance");
        assertThat(incomeCreated.getBody().type()).isEqualTo(CategoryType.INCOME);
        assertThat(incomeCreated.getBody().isDefault()).isFalse();

        ResponseEntity<CategoryResponse[]> expenseList = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class);
        assertThat(expenseList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Arrays.asList(expenseList.getBody()))
                .extracting(CategoryResponse::name)
                .contains("Café");

        ResponseEntity<CategoryResponse[]> incomeList = restTemplate.exchange(
                "/api/v1/categories?type=INCOME",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class);
        assertThat(incomeList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Arrays.asList(incomeList.getBody()))
                .extracting(CategoryResponse::name)
                .contains("Freelance");
    }

    @Test
    void rejectsDuplicateNameCaseAndAccentInsensitiveWithinSameTypeButAllowsDifferentType() {
        String accessToken = registerVerifyAndLogin("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        ResponseEntity<CategoryResponse> first = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Café", CategoryType.EXPENSE, "#D97706", "coffee"),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        for (String duplicateCandidate : List.of("Café", "cafe", "CAFÉ")) {
            ResponseEntity<ApiErrorResponse> conflict = restTemplate.exchange(
                    "/api/v1/categories",
                    HttpMethod.POST,
                    new HttpEntity<>(
                            new CreateCategoryRequest(duplicateCandidate, CategoryType.EXPENSE, "#F97316", "coffee"),
                            bearerHeaders(accessToken)),
                    ApiErrorResponse.class);
            assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(conflict.getBody()).isNotNull();
            assertThat(conflict.getBody().code()).isEqualTo("CATEGORY_NAME_ALREADY_EXISTS");
        }

        ResponseEntity<ApiErrorResponse> duplicateSeeded = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("comida", CategoryType.EXPENSE, "#F97316", "utensils"),
                        bearerHeaders(accessToken)),
                ApiErrorResponse.class);
        assertThat(duplicateSeeded.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(duplicateSeeded.getBody()).isNotNull();
        assertThat(duplicateSeeded.getBody().code()).isEqualTo("CATEGORY_NAME_ALREADY_EXISTS");

        ResponseEntity<CategoryResponse> giftsExpense = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Regalos", CategoryType.EXPENSE, "#EC4899", "gift"),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(giftsExpense.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<CategoryResponse> giftsIncome = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Regalos", CategoryType.INCOME, "#10B981", "gift"),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(giftsIncome.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(giftsIncome.getBody()).isNotNull();
        assertThat(giftsIncome.getBody().id()).isNotEqualTo(giftsExpense.getBody().id());
    }

    @Test
    void rejectsInvalidNameTypeColorOrIconOnCreate() {
        String accessToken = registerVerifyAndLogin("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        List<CreateCategoryRequest> invalidRequests = List.of(
                new CreateCategoryRequest("   ", CategoryType.EXPENSE, "#F97316", "coffee"),
                new CreateCategoryRequest("A".repeat(41), CategoryType.EXPENSE, "#F97316", "coffee"),
                new CreateCategoryRequest("Válido", null, "#F97316", "coffee"),
                new CreateCategoryRequest("Válido", CategoryType.EXPENSE, "azul", "coffee"),
                new CreateCategoryRequest("Válido", CategoryType.EXPENSE, "#000000", "coffee"),
                new CreateCategoryRequest("Válido", CategoryType.EXPENSE, "#F97316", "custom-svg"));

        for (CreateCategoryRequest invalid : invalidRequests) {
            ResponseEntity<ApiErrorResponse> response = restTemplate.exchange(
                    "/api/v1/categories",
                    HttpMethod.POST,
                    new HttpEntity<>(invalid, bearerHeaders(accessToken)),
                    ApiErrorResponse.class);
            assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(response.getBody()).isNotNull();
            assertThat(response.getBody().code()).isEqualTo("VALIDATION_ERROR");
        }
    }

    @Test
    void allowsSecondUserToReuseCategoryNameAndRequiresAuthenticationOnCreate() {
        String tokenA = registerVerifyAndLogin("Usuario Uno", "uno@mail.com", "ClaveUno123");
        String tokenB = registerVerifyAndLogin("Usuario Dos", "dos@mail.com", "ClaveDos123");

        ResponseEntity<CategoryResponse> createdByA = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Gimnasio", CategoryType.EXPENSE, "#EF4444", "dumbbell"),
                        bearerHeaders(tokenA)),
                CategoryResponse.class);
        assertThat(createdByA.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<CategoryResponse> createdByB = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Gimnasio", CategoryType.EXPENSE, "#3B82F6", "dumbbell"),
                        bearerHeaders(tokenB)),
                CategoryResponse.class);
        assertThat(createdByB.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(createdByB.getBody()).isNotNull();
        assertThat(createdByB.getBody().id()).isNotEqualTo(createdByA.getBody().id());

        ResponseEntity<CategoryResponse[]> listOfB = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(tokenB)),
                CategoryResponse[].class);
        assertThat(listOfB.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(Arrays.asList(listOfB.getBody()))
                .filteredOn(cat -> "Gimnasio".equals(cat.name()))
                .hasSize(1)
                .allSatisfy(cat -> assertThat(cat.id()).isEqualTo(createdByB.getBody().id()));

        ResponseEntity<ApiErrorResponse> unauthenticatedCreate = restTemplate.postForEntity(
                "/api/v1/categories",
                new CreateCategoryRequest("Sin sesión", CategoryType.EXPENSE, "#F97316", "coffee"),
                ApiErrorResponse.class);
        assertThat(unauthenticatedCreate.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unauthenticatedCreate.getBody()).isNotNull();
        assertThat(unauthenticatedCreate.getBody().code()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void createsSubcategoriesInheritingTypeAndReturnsNestedChildrenInList() {
        String accessToken = registerVerifyAndLogin("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        CategoryResponse[] initialExpenses = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class).getBody();
        CategoryResponse comida = Arrays.stream(initialExpenses)
                .filter(cat -> "Comida".equals(cat.name()))
                .findFirst()
                .orElseThrow();

        ResponseEntity<CategoryResponse> mercado = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Mercado", null, "#D97706", "shopping-bag", comida.id()),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(mercado.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(mercado.getBody()).isNotNull();
        assertThat(mercado.getBody().name()).isEqualTo("Mercado");
        assertThat(mercado.getBody().type()).isEqualTo(CategoryType.EXPENSE);
        assertThat(mercado.getBody().parentId()).isEqualTo(comida.id());
        assertThat(mercado.getBody().color()).isEqualTo("#D97706");
        assertThat(mercado.getBody().icon()).isEqualTo("shopping-bag");
        assertThat(mercado.getBody().isDefault()).isFalse();
        assertThat(mercado.getBody().children()).isEmpty();

        ResponseEntity<CategoryResponse> restaurantes = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Restaurantes", null, null, null, comida.id()),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(restaurantes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(restaurantes.getBody()).isNotNull();
        assertThat(restaurantes.getBody().type()).isEqualTo(CategoryType.EXPENSE);
        assertThat(restaurantes.getBody().color()).isEqualTo(comida.color());
        assertThat(restaurantes.getBody().icon()).isEqualTo(comida.icon());

        CategoryResponse[] initialIncomes = restTemplate.exchange(
                "/api/v1/categories?type=INCOME",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class).getBody();
        CategoryResponse salario = Arrays.stream(initialIncomes)
                .filter(cat -> "Salario".equals(cat.name()))
                .findFirst()
                .orElseThrow();

        ResponseEntity<CategoryResponse> bonos = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Bonos", null, "#10B981", "gift", salario.id()),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(bonos.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(bonos.getBody()).isNotNull();
        assertThat(bonos.getBody().type()).isEqualTo(CategoryType.INCOME);

        ResponseEntity<CategoryResponse[]> nestedExpenses = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class);
        assertThat(nestedExpenses.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<CategoryResponse> expenseRoots = Arrays.asList(nestedExpenses.getBody());
        assertThat(expenseRoots).hasSize(6);
        assertThat(expenseRoots).extracting(CategoryResponse::name)
                .doesNotContain("Mercado", "Restaurantes");
        CategoryResponse comidaWithChildren = expenseRoots.stream()
                .filter(cat -> "Comida".equals(cat.name()))
                .findFirst()
                .orElseThrow();
        assertThat(comidaWithChildren.children())
                .extracting(CategoryResponse::name)
                .containsExactly("Mercado", "Restaurantes");
    }

    @Test
    void rejectsThirdLevelSubcategoryAndMismatchedType() {
        String accessToken = registerVerifyAndLogin("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        CategoryResponse[] initialExpenses = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class).getBody();
        CategoryResponse comida = Arrays.stream(initialExpenses)
                .filter(cat -> "Comida".equals(cat.name()))
                .findFirst()
                .orElseThrow();

        ResponseEntity<CategoryResponse> child = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Mercado", null, "#F97316", "shopping-bag", comida.id()),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(child.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<ApiErrorResponse> thirdLevel = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Frutas", null, "#F97316", "utensils", child.getBody().id()),
                        bearerHeaders(accessToken)),
                ApiErrorResponse.class);
        assertThat(thirdLevel.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(thirdLevel.getBody()).isNotNull();
        assertThat(thirdLevel.getBody().code()).isEqualTo("VALIDATION_ERROR");

        ResponseEntity<ApiErrorResponse> mismatchedType = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Café", CategoryType.INCOME, "#F97316", "coffee", comida.id()),
                        bearerHeaders(accessToken)),
                ApiErrorResponse.class);
        assertThat(mismatchedType.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(mismatchedType.getBody()).isNotNull();
        assertThat(mismatchedType.getBody().code()).isEqualTo("VALIDATION_ERROR");
    }

    @Test
    void rejectsDuplicateSubcategoryNameWithinSameParentButAllowsSameNameInDifferentParent() {
        String accessToken = registerVerifyAndLogin("Ana Gómez", "ana@mail.com", "ClaveSegura123");

        CategoryResponse[] initialExpenses = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(accessToken)),
                CategoryResponse[].class).getBody();
        CategoryResponse comida = Arrays.stream(initialExpenses)
                .filter(cat -> "Comida".equals(cat.name()))
                .findFirst()
                .orElseThrow();
        CategoryResponse transporte = Arrays.stream(initialExpenses)
                .filter(cat -> "Transporte".equals(cat.name()))
                .findFirst()
                .orElseThrow();

        ResponseEntity<CategoryResponse> first = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Café", null, "#D97706", "coffee", comida.id()),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(first.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        for (String duplicate : List.of("Café", "cafe", "CAFÉ")) {
            ResponseEntity<ApiErrorResponse> conflict = restTemplate.exchange(
                    "/api/v1/categories",
                    HttpMethod.POST,
                    new HttpEntity<>(
                            new CreateCategoryRequest(duplicate, null, "#D97706", "coffee", comida.id()),
                            bearerHeaders(accessToken)),
                    ApiErrorResponse.class);
            assertThat(conflict.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
            assertThat(conflict.getBody()).isNotNull();
            assertThat(conflict.getBody().code()).isEqualTo("CATEGORY_NAME_ALREADY_EXISTS");
        }

        ResponseEntity<CategoryResponse> sameNameDifferentParent = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Café", null, "#3B82F6", "coffee", transporte.id()),
                        bearerHeaders(accessToken)),
                CategoryResponse.class);
        assertThat(sameNameDifferentParent.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(sameNameDifferentParent.getBody()).isNotNull();
        assertThat(sameNameDifferentParent.getBody().parentId()).isEqualTo(transporte.id());
    }

    @Test
    void rejectsSubcategoryUnderForeignOrNonExistentParentAndIsolatesBetweenUsers() {
        String tokenA = registerVerifyAndLogin("Usuario Uno", "uno@mail.com", "ClaveUno123");
        String tokenB = registerVerifyAndLogin("Usuario Dos", "dos@mail.com", "ClaveDos123");

        CategoryResponse[] rootsOfA = restTemplate.exchange(
                "/api/v1/categories?type=EXPENSE",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(tokenA)),
                CategoryResponse[].class).getBody();
        Long parentOfA = rootsOfA[0].id();

        ResponseEntity<CategoryResponse> subOfA = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Privada A", null, "#F97316", "coffee", parentOfA),
                        bearerHeaders(tokenA)),
                CategoryResponse.class);
        assertThat(subOfA.getStatusCode()).isEqualTo(HttpStatus.CREATED);

        ResponseEntity<ApiErrorResponse> foreignParentAttempt = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Intrusa", null, "#F97316", "coffee", parentOfA),
                        bearerHeaders(tokenB)),
                ApiErrorResponse.class);
        assertThat(foreignParentAttempt.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(foreignParentAttempt.getBody()).isNotNull();
        assertThat(foreignParentAttempt.getBody().code()).isEqualTo("NOT_FOUND");

        ResponseEntity<ApiErrorResponse> missingParentAttempt = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.POST,
                new HttpEntity<>(
                        new CreateCategoryRequest("Huérfana", null, "#F97316", "coffee", 999999L),
                        bearerHeaders(tokenB)),
                ApiErrorResponse.class);
        assertThat(missingParentAttempt.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(missingParentAttempt.getBody()).isNotNull();
        assertThat(missingParentAttempt.getBody().code()).isEqualTo("NOT_FOUND");

        CategoryResponse[] listOfB = restTemplate.exchange(
                "/api/v1/categories",
                HttpMethod.GET,
                new HttpEntity<>(bearerHeaders(tokenB)),
                CategoryResponse[].class).getBody();
        assertThat(Arrays.stream(listOfB)
                .flatMap(root -> root.children().stream())
                .map(CategoryResponse::name))
                .doesNotContain("Privada A");
    }

    private String registerVerifyAndLogin(String name, String email, String password) {
        registerUser(name, email, password);
        String token = awaitSentTokenFor(email);
        ResponseEntity<MessageResponse> verified = restTemplate.postForEntity(
                "/api/v1/auth/verify-email",
                new VerifyEmailRequest(token),
                MessageResponse.class);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        return loginAndGetAccessToken(email, password);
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
