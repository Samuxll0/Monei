package com.monei.transactions;

import com.monei.accounts.Account;
import com.monei.accounts.AccountBalanceService;
import com.monei.accounts.AccountRepository;
import com.monei.categories.Category;
import com.monei.categories.CategoryRepository;
import com.monei.categories.CategoryType;
import com.monei.categories.dto.CategoryResponse;
import com.monei.common.error.ApiException;
import com.monei.common.validation.MoneyValidator;
import com.monei.tags.TagService;
import com.monei.tags.dto.TagResponse;
import com.monei.transactions.dto.CreateTransactionRequest;
import com.monei.transactions.dto.PagedTransactionsResponse;
import com.monei.transactions.dto.TransactionResponse;
import com.monei.transactions.dto.TransactionTotalsResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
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
    private static final int MAX_NOTE_LENGTH = 255;
    private static final int MAX_SEARCH_QUERY_LENGTH = 100;
    private static final int MAX_PAGE_SIZE = 100;
    private static final Sort LIST_SORT = Sort.by(
            Sort.Order.desc("occurredOn"),
            Sort.Order.desc("id"));

    private final TransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final CategoryRepository categoryRepository;
    private final AccountBalanceService accountBalanceService;
    private final TagService tagService;
    private final Clock clock;

    public TransactionService(
            TransactionRepository transactionRepository,
            AccountRepository accountRepository,
            CategoryRepository categoryRepository,
            AccountBalanceService accountBalanceService,
            TagService tagService,
            Clock clock) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.categoryRepository = categoryRepository;
        this.accountBalanceService = accountBalanceService;
        this.tagService = tagService;
        this.clock = clock;
    }

    /**
     * Registra un gasto, ingreso o transferencia validando cuentas activas, moneda/categoría y etiquetas en una sola transacción.
     */
    @Transactional
    public TransactionResponse createTransaction(Long userId, CreateTransactionRequest request) {
        return createTransaction(userId, request, TransactionSource.APP);
    }

    /**
     * Registra un movimiento asociando explícitamente el canal de origen ({@code APP}, {@code WHATSAPP}, etc.).
     */
    @Transactional
    public TransactionResponse createTransaction(
            Long userId,
            CreateTransactionRequest request,
            TransactionSource source) {
        TransactionSource effectiveSource = source == null ? TransactionSource.APP : source;
        return persistTransaction(userId, null, request, false, effectiveSource);
    }

    /**
     * Reemplaza un movimiento existente validando pertenencia, saldos, conversión entre tipos y etiquetas en una sola transacción.
     */
    @Transactional
    public TransactionResponse updateTransaction(Long userId, Long transactionId, CreateTransactionRequest request) {
        Transaction existing = transactionRepository.findByIdAndUserId(transactionId, userId)
                .orElseThrow(() -> ApiException.notFound("Movimiento no encontrado."));
        return persistTransaction(userId, existing, request, true, existing.getSource());
    }

    /**
     * Obtiene el detalle de un movimiento del usuario autenticado.
     */
    @Transactional(readOnly = true)
    public TransactionResponse getTransactionById(Long userId, Long transactionId) {
        Transaction tx = transactionRepository.findByIdAndUserId(transactionId, userId)
                .orElseThrow(() -> ApiException.notFound("Movimiento no encontrado."));

        List<Account> userAccounts = accountRepository.findAllByUserId(userId);
        Map<Long, Account> accountsById = userAccounts.stream()
                .collect(Collectors.toMap(Account::getId, Function.identity()));
        Map<Long, BigDecimal> balancesByAccountId =
                accountBalanceService.calculateBalancesByAccountId(userId, userAccounts);
        Category category = tx.getCategoryId() == null
                ? null
                : categoryRepository.findByIdAndUserId(tx.getCategoryId(), userId).orElse(null);
        Category parentCategory = category == null || category.getParentId() == null
                ? null
                : categoryRepository.findByIdAndUserId(category.getParentId(), userId).orElse(null);

        Map<Long, CategoryResponse> categoriesById = category == null
                ? Map.of()
                : Map.of(category.getId(), CategoryResponse.from(category));

        return toResponse(tx, userId, accountsById, balancesByAccountId, categoriesById, parentCategory);
    }

    /**
     * Elimina físicamente un movimiento del usuario autenticado dentro de una transacción,
     * limpiando en cascada sus etiquetas asociadas y revirtiendo el efecto en los saldos.
     */
    @Transactional
    public void deleteTransaction(Long userId, Long transactionId) {
        Transaction existing = transactionRepository.findByIdAndUserId(transactionId, userId)
                .orElseThrow(() -> ApiException.notFound("Movimiento no encontrado."));
        transactionRepository.delete(existing);
        transactionRepository.flush();
    }

    private TransactionResponse persistTransaction(
            Long userId,
            Transaction existing,
            CreateTransactionRequest request,
            boolean replaceTags,
            TransactionSource source) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Revisa los datos enviados.");
        }
        validateSupportedType(request.type());
        BigDecimal amount = normalizeAndValidateAmount(request.amount());
        Long allowedArchivedOriginId = existing == null ? null : existing.getAccountId();
        Long allowedArchivedDestId = existing == null ? null : existing.getToAccountId();
        Account account = requireAccountForMutation(userId, request.accountId(), allowedArchivedOriginId);
        String note = normalizeAndValidateNote(request.note());

        if (request.type() == TransactionType.TRANSFER) {
            return persistTransfer(
                    userId, existing, request, amount, account, allowedArchivedDestId, note, replaceTags, source);
        }

        if (request.toAccountId() != null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Solo las transferencias pueden indicar cuenta de destino.");
        }

        Category category = requireCategoryForType(userId, request.categoryId(), request.type());
        LocalDate occurredOn = validateOccurredOn(request.occurredOn());

        Transaction target;
        if (existing == null) {
            target = new Transaction(
                    userId,
                    account.getId(),
                    category.getId(),
                    request.type(),
                    null,
                    amount,
                    account.getCurrency(),
                    occurredOn,
                    note,
                    source);
        } else {
            existing.update(
                    account.getId(),
                    category.getId(),
                    request.type(),
                    null,
                    amount,
                    account.getCurrency(),
                    occurredOn,
                    note);
            target = existing;
        }

        Transaction saved = transactionRepository.saveAndFlush(target);
        if (replaceTags || (request.tags() != null && !request.tags().isEmpty())) {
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
                null,
                null,
                null,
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

    private TransactionResponse persistTransfer(
            Long userId,
            Transaction existing,
            CreateTransactionRequest request,
            BigDecimal amount,
            Account originAccount,
            Long allowedArchivedDestId,
            String note,
            boolean replaceTags,
            TransactionSource source) {
        if (request.categoryId() != null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Las transferencias no llevan categoría.");
        }
        if (request.toAccountId() == null) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La cuenta de destino es obligatoria.");
        }
        Account destinationAccount = requireAccountForMutation(userId, request.toAccountId(), allowedArchivedDestId);
        if (originAccount.getId().equals(destinationAccount.getId())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La cuenta de origen y destino deben ser diferentes.");
        }
        if (originAccount.getCurrency() != destinationAccount.getCurrency()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "CURRENCY_MISMATCH",
                    "En esta versión solo puedes transferir entre cuentas con la misma moneda.");
        }

        LocalDate occurredOn = validateOccurredOn(
                request.occurredOn() != null ? request.occurredOn() : LocalDate.now(clock.withZone(APP_ZONE)));

        Transaction target;
        if (existing == null) {
            target = new Transaction(
                    userId,
                    originAccount.getId(),
                    null,
                    TransactionType.TRANSFER,
                    destinationAccount.getId(),
                    amount,
                    originAccount.getCurrency(),
                    occurredOn,
                    note,
                    source);
        } else {
            existing.update(
                    originAccount.getId(),
                    null,
                    TransactionType.TRANSFER,
                    destinationAccount.getId(),
                    amount,
                    originAccount.getCurrency(),
                    occurredOn,
                    note);
            target = existing;
        }

        Transaction saved = transactionRepository.saveAndFlush(target);
        if (replaceTags || (request.tags() != null && !request.tags().isEmpty())) {
            tagService.attachTagsToTransaction(userId, saved.getId(), request.tags());
        }

        List<TagResponse> tags = tagService.getTagsForTransaction(userId, saved.getId());
        Map<Long, BigDecimal> balances = accountBalanceService
                .calculateBalancesByAccountId(userId, List.of(originAccount, destinationAccount));

        return new TransactionResponse(
                saved.getId(),
                saved.getType(),
                originAccount.getId(),
                originAccount.getName(),
                balances.getOrDefault(originAccount.getId(), originAccount.getInitialBalance()),
                destinationAccount.getId(),
                destinationAccount.getName(),
                balances.getOrDefault(destinationAccount.getId(), destinationAccount.getInitialBalance()),
                null,
                null,
                null,
                null,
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
        return listTransactions(userId, page, size, TransactionFilter.EMPTY);
    }

    /**
     * Lista movimientos paginados y filtrados del usuario autenticado junto con los totales
     * agregados de todo el conjunto filtrado (excluyendo transferencias).
     */
    @Transactional(readOnly = true)
    public PagedTransactionsResponse listTransactions(
            Long userId,
            int page,
            int size,
            TransactionFilter filter) {
        if (page < 0 || size < 1) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Parámetros de paginación inválidos. 'page' debe ser >= 0 y 'size' mayor o igual a 1.");
        }

        TransactionFilter safeFilter = filter == null ? TransactionFilter.EMPTY : filter;
        String normalizedSearchQuery = normalizeSearchQuery(safeFilter.q());
        validateFilter(safeFilter, normalizedSearchQuery);

        List<Long> cleanCategoryIds = sanitizeIds(safeFilter.categoryIds());
        List<Long> cleanAccountIds = sanitizeIds(safeFilter.accountIds());
        boolean categoryFilterRequested = !cleanCategoryIds.isEmpty();

        List<Long> expandedCategoryIds = categoryFilterRequested
                ? categoryRepository.findIdsWithChildrenByUserId(userId, cleanCategoryIds)
                : List.of();

        TransactionFilter normalizedFilter = new TransactionFilter(
                safeFilter.from(),
                safeFilter.to(),
                cleanCategoryIds,
                cleanAccountIds,
                safeFilter.type(),
                safeFilter.minAmount(),
                safeFilter.maxAmount(),
                normalizedSearchQuery);

        Specification<Transaction> spec = TransactionSpecifications.build(
                userId, normalizedFilter, expandedCategoryIds, categoryFilterRequested);

        int effectiveSize = Math.min(size, MAX_PAGE_SIZE);
        Pageable pageable = PageRequest.of(page, effectiveSize, LIST_SORT);
        Page<Transaction> result = transactionRepository.findAll(spec, pageable);

        TransactionTotalsResponse totals = result.getTotalElements() == 0
                ? TransactionTotalsResponse.ZERO
                : transactionRepository.calculateTotals(spec);

        if (result.isEmpty()) {
            return new PagedTransactionsResponse(
                    List.of(),
                    result.getNumber(),
                    result.getSize(),
                    result.getTotalElements(),
                    result.hasNext(),
                    totals);
        }

        List<Long> txIds = result.getContent().stream().map(Transaction::getId).toList();
        Map<Long, List<TagResponse>> tagsByTxId = tagService.getTagsForTransactions(userId, txIds);

        List<TransactionResponse> content = result.getContent().stream()
                .map(tx -> toListItemResponse(tx, tagsByTxId.getOrDefault(tx.getId(), List.of())))
                .toList();

        return new PagedTransactionsResponse(
                content,
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.hasNext(),
                totals);
    }

    private void validateFilter(TransactionFilter filter, String normalizedSearchQuery) {
        if (normalizedSearchQuery != null && normalizedSearchQuery.length() > MAX_SEARCH_QUERY_LENGTH) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La búsqueda no puede superar los 100 caracteres.",
                    List.of("q: La búsqueda no puede superar los 100 caracteres."));
        }
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "La fecha inicial no puede ser mayor que la fecha final.",
                    List.of("from: La fecha inicial no puede ser mayor que la fecha final."));
        }
        validateOptionalFilterAmount(filter.minAmount(), "minAmount");
        validateOptionalFilterAmount(filter.maxAmount(), "maxAmount");
        if (filter.minAmount() != null
                && filter.maxAmount() != null
                && filter.minAmount().compareTo(filter.maxAmount()) > 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El monto mínimo no puede ser mayor que el monto máximo.",
                    List.of("minAmount: El monto mínimo no puede ser mayor que el monto máximo."));
        }
    }

    private String normalizeSearchQuery(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        return raw.trim();
    }

    private void validateOptionalFilterAmount(BigDecimal amount, String fieldName) {
        if (amount == null) {
            return;
        }
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El monto del filtro no puede ser negativo.",
                    List.of(fieldName + ": El monto no puede ser negativo."));
        }
        if (amount.scale() > 2) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El monto del filtro admite máximo 2 decimales.",
                    List.of(fieldName + ": El monto admite máximo 2 decimales."));
        }
        if (amount.compareTo(MoneyValidator.MAX_EXCLUSIVE) >= 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El monto del filtro debe ser menor a 1.000.000.000.000.",
                    List.of(fieldName + ": El monto debe ser menor a 1.000.000.000.000."));
        }
    }

    private List<Long> sanitizeIds(List<Long> rawIds) {
        if (rawIds == null || rawIds.isEmpty()) {
            return List.of();
        }
        return rawIds.stream().filter(Objects::nonNull).distinct().toList();
    }

    private TransactionResponse toListItemResponse(Transaction tx, List<TagResponse> tags) {
        Account account = tx.getAccount();
        Account toAccount = tx.getToAccount();
        Category category = tx.getCategory();

        return new TransactionResponse(
                tx.getId(),
                tx.getType(),
                tx.getAccountId(),
                account == null ? null : account.getName(),
                null,
                tx.getToAccountId(),
                toAccount == null ? null : toAccount.getName(),
                null,
                tx.getCategoryId(),
                category == null ? null : category.getName(),
                category == null ? null : category.getColor(),
                category == null ? null : category.getIcon(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getOccurredOn(),
                tx.getNote(),
                tx.getSource(),
                tags,
                tx.getCreatedAt());
    }

    private TransactionResponse toResponse(
            Transaction tx,
            Long userId,
            Map<Long, Account> accountsById,
            Map<Long, BigDecimal> balancesByAccountId,
            Map<Long, CategoryResponse> categoriesById,
            Category parentCategory) {
        Account account = accountsById.get(tx.getAccountId());
        Account toAccount = tx.getToAccountId() == null ? null : accountsById.get(tx.getToAccountId());
        CategoryResponse category = tx.getCategoryId() == null ? null : categoriesById.get(tx.getCategoryId());
        BigDecimal balance = account == null
                ? null
                : balancesByAccountId.getOrDefault(account.getId(), account.getInitialBalance());
        BigDecimal toBalance = toAccount == null
                ? null
                : balancesByAccountId.getOrDefault(toAccount.getId(), toAccount.getInitialBalance());
        List<TagResponse> tags = tagService.getTagsForTransaction(userId, tx.getId());

        return new TransactionResponse(
                tx.getId(),
                tx.getType(),
                tx.getAccountId(),
                account == null ? null : account.getName(),
                balance,
                tx.getToAccountId(),
                toAccount == null ? null : toAccount.getName(),
                toBalance,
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
                tx.getCreatedAt(),
                account == null ? null : account.isArchived(),
                toAccount == null ? null : toAccount.isArchived(),
                parentCategory == null ? null : parentCategory.getId(),
                parentCategory == null ? null : parentCategory.getName());
    }

    private void validateSupportedType(TransactionType type) {
        if (type == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El tipo de movimiento es obligatorio.");
        }
    }

    private BigDecimal normalizeAndValidateAmount(BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El monto debe ser mayor a 0.");
        }
        if (amount.scale() > 2) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "El monto admite máximo 2 decimales.");
        }
        if (amount.compareTo(MoneyValidator.MAX_EXCLUSIVE) >= 0) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "El monto debe ser menor a 1.000.000.000.000.");
        }
        return amount.setScale(2, RoundingMode.UNNECESSARY);
    }

    private Account requireAccountForMutation(Long userId, Long accountId, Long allowedArchivedAccountId) {
        if (accountId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "La cuenta es obligatoria.");
        }
        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> ApiException.notFound("Cuenta no encontrada."));
        if (account.isArchived() && !account.getId().equals(allowedArchivedAccountId)) {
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
