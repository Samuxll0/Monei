package com.monei.transactions;

import com.monei.accounts.Account;
import com.monei.accounts.AccountBalanceService;
import com.monei.accounts.AccountRepository;
import com.monei.categories.Category;
import com.monei.categories.CategoryRepository;
import com.monei.categories.CategoryService;
import com.monei.categories.CategoryType;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiException;
import com.monei.tags.TagService;
import com.monei.tags.dto.TagResponse;
import com.monei.transactions.dto.CreateTransactionRequest;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lógica de negocio para registro y consulta básica de movimientos financieros.
 */
@Service
public class TransactionService {

    private static final ZoneId APP_ZONE = ZoneId.of("America/Bogota");
    private static final LocalDate MIN_OCCURRED_ON = LocalDate.of(2000, 1, 1);
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("99999999999999999.99");
    private static final int MAX_NOTE_LENGTH = 255;
    private static final int MAX_PAGE_SIZE = 100;

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final CategoryService categoryService;
    private final AccountBalanceService accountBalanceService;
    private final TagService tagService;
    private final Clock clock;

    public TransactionService(
            TransactionRepository transactionRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            CategoryService categoryService,
            AccountBalanceService accountBalanceService,
            TagService tagService,
            Clock clock) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.categoryService = categoryService;
        this.accountBalanceService = accountBalanceService;
        this.tagService = tagService;
        this.clock = clock;
    }

    /**
     * Registra un gasto o ingreso validando cuenta activa, categoría compatible, monto, fecha y etiquetas en una sola transacción.
     */
    @Transactional
    public TransactionResponse createTransaction(Long userId, CreateTransactionRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Revisa los datos enviados.");
        }
        validateSupportedType(request.type());
        BigDecimal amount = normalizeAndValidateAmount(request.amount());
        Account account = requireActiveAccount(userId, request.accountId());
        Category category = requireCategoryForType(userId, request.categoryId(), request.type());
        LocalDate occurredOn = validateOccurredOn(request.occurredOn());
        String note = normalizeAndValidateNote(request.note());

        Transaction saved = transactionRepository.saveAndFlush(new Transaction(
                userId,
                account.getId(),
                category.getId(),
                request.type(),
                null,
                amount,
                account.getCurrency(),
                occurredOn,
                note,
                TransactionSource.APP));

        if (request.tags() != null && !request.tags().isEmpty()) {
            tagService.attachTagsToTransaction(userId, saved.getId(), request.tags());
        }

        List<TagResponse> tags = tagService.getTagsForTransaction(userId, saved.getId());
        BigDecimal accountBalance = accountBalanceService
                .calculateBalancesByAccountId(userId, List.of(account))
                .getOrDefault(account.getId(), account.getInitialBalance());

        return new TransactionResponse(
                saved.getId(),
                saved.getType(),
                account.getId(),
                account.getName(),
                accountBalance,
                category.getId(),
                category.getName(),
                category.getColor(),
                category.getIcon(),
                saved.getAmount(),
                saved.getCurrency(),
                saved.getOccurredOn(),
                saved.getNote(),
                saved.getSource(),
                tags,
                saved.getCreatedAt());
    }

    /**
     * Lista movimientos paginados del usuario autenticado ordenados del más reciente al más antiguo.
     */
    @Transactional(readOnly = true)
    public PagedTransactionsResponse listTransactions(Long userId, int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Parámetros de paginación inválidos. 'page' debe ser >= 0 y 'size' entre 1 y 100.");
        }

        Page<Transaction> result = transactionRepository.findAllByUserIdOrderByOccurredOnDescIdDesc(
                userId, PageRequest.of(page, size));
        if (result.isEmpty()) {
            return new PagedTransactionsResponse(List.of(), page, size, result.getTotalElements(), result.hasNext());
        }

        List<Account> userAccounts = accountRepository.findAllByUserId(userId);
        Map<Long, Account> accountsById = userAccounts.stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
        Map<Long, BigDecimal> balancesByAccountId =
                accountBalanceService.calculateBalancesByAccountId(userId, userAccounts);
        Map<Long, CategoryResponse> categoriesById = flattenCategories(categoryService.listCategories(userId, null));

        List<TransactionResponse> content = result.getContent().stream()
                .map(tx -> toResponse(tx, userId, accountsById, balancesByAccountId, categoriesById))
                .toList();

        return new PagedTransactionsResponse(
                content, result.getNumber(), result.getSize(), result.getTotalElements(), result.hasNext());
    }

    private TransactionResponse toResponse(
            Transaction tx,
            Long userId,
            Map<Long, Account> accountsById,
            Map<Long, BigDecimal> balancesByAccountId,
            Map<Long, CategoryResponse> categoriesById) {
        Account account = accountsById.get(tx.getAccountId());
        CategoryResponse category = tx.getCategoryId() == null ? null : categoriesById.get(tx.getCategoryId());
        BigDecimal balance = account == null
                ? null
                : balancesByAccountId.getOrDefault(account.getId(), account.getInitialBalance());
        List<TagResponse> tags = tagService.getTagsForTransaction(userId, tx.getId());

        return new TransactionResponse(
                tx.getId(),
                tx.getType(),
                tx.getAccountId(),
                account == null ? null : account.getName(),
                balance,
                tx.getCategoryId(),
                category == null ? null : category.name(),
                category == null ? null : category.color(),
                category == null ? null : category.icon(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getOccurredOn(),
                tx.getNote(),
                tx.getSource(),
                tags,
                tx.getCreatedAt());
    }

    private Map<Long, CategoryResponse> flattenCategories(List<CategoryResponse> roots) {
        Map<Long, CategoryResponse> byId = new HashMap<>();
        for (CategoryResponse root : roots) {
            byId.put(root.id(), root);
            if (root.children() != null) {
                for (CategoryResponse child : root.children()) {
                    byId.put(child.id(), child);
                }
            }
        }
        return byId;
    }

    private void validateSupportedType(TransactionType type) {
        if (type == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El tipo de movimiento es obligatorio.");
        }
        if (type != TransactionType.EXPENSE && type != TransactionType.INCOME) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Las transferencias aún no están disponibles en esta versión.");
        }
    }

    private BigDecimal normalizeAndValidateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El monto debe ser mayor a 0.");
        }
        BigDecimal stripped = amount.stripTrailingZeros();
        if (stripped.scale() > 2) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El monto admite máximo 2 decimales.");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El monto excede el máximo permitido.");
        }
        return stripped.setScale(2, RoundingMode.UNNECESSARY);
    }

    private Account requireActiveAccount(Long userId, Long accountId) {
        if (accountId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "La cuenta es obligatoria.");
        }
        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> ApiException.notFound("Cuenta no encontrada."));
        if (account.isArchived()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "ACCOUNT_ARCHIVED",
                    "La cuenta seleccionada está archivada y no admite nuevos movimientos.");
        }
        return account;
    }

    private Category requireCategoryForType(Long userId, Long categoryId, TransactionType type) {
        if (categoryId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "La categoría es obligatoria.");
        }
        Category category = categoryRepository.findByIdAndUserId(categoryId, userId)
                .orElseThrow(() -> ApiException.notFound("Categoría no encontrada."));
        CategoryType expectedCategoryType =
                type == TransactionType.INCOME ? CategoryType.INCOME : CategoryType.EXPENSE;
        if (category.getType() != expectedCategoryType) {
            String message = expectedCategoryType == CategoryType.INCOME
                    ? "La categoría seleccionada no corresponde a un ingreso."
                    : "La categoría seleccionada no corresponde a un gasto.";
            throw new ApiException(HttpStatus.BAD_REQUEST, "CATEGORY_TYPE_MISMATCH", message);
        }
        return category;
    }

    private LocalDate validateOccurredOn(LocalDate occurredOn) {
        if (occurredOn == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "La fecha del movimiento es obligatoria.");
        }
        LocalDate today = LocalDate.now(clock.withZone(APP_ZONE));
        LocalDate maxAllowed = today.plusYears(1);
        if (occurredOn.isBefore(MIN_OCCURRED_ON) || occurredOn.isAfter(maxAllowed)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La fecha debe estar entre 2000-01-01 y un año a partir de hoy.");
        }
        return occurredOn;
    }

    private String normalizeAndValidateNote(String rawNote) {
        if (rawNote == null) {
            return null;
        }
        String trimmed = rawNote.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_NOTE_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La nota no puede superar los 255 caracteres.");
        }
        return trimmed;
    }
}
