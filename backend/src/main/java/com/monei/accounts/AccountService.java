package com.monei.accounts;

import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountSummaryResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.accounts.dto.CreateAccountRequest;
import com.monei.accounts.dto.DeleteAccountResponse;
import com.monei.accounts.dto.UpdateAccountRequest;
import com.monei.common.Currency;
import com.monei.common.error.ApiException;
import com.monei.settings.UserSettingsService;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Casos de uso de creación y gestión de cuentas financieras.
 */
@Service
public class AccountService {

    private static final int MAX_NAME_LENGTH = 50;
    private static final BigDecimal MAX_INITIAL_BALANCE = new BigDecimal("99999999999999999.99");

    private final AccountRepository accountRepository;
    private final AccountBalanceService accountBalanceService;
    private final AccountTransactionPresenceProvider transactionPresenceProvider;
    private final UserRepository userRepository;
    private final UserSettingsService userSettingsService;

    public AccountService(
            AccountRepository accountRepository,
            AccountBalanceService accountBalanceService,
            AccountTransactionPresenceProvider transactionPresenceProvider,
            UserRepository userRepository,
            UserSettingsService userSettingsService) {
        this.accountRepository = accountRepository;
        this.accountBalanceService = accountBalanceService;
        this.transactionPresenceProvider = transactionPresenceProvider;
        this.userRepository = userRepository;
        this.userSettingsService = userSettingsService;
    }

    @Transactional(readOnly = true)
    public AccountsListResponse listAccounts(Long userId, boolean includeArchived) {
        verifyActiveUser(userId);

        List<Account> accounts = includeArchived
                ? accountRepository.findAllByUserIdOrdered(userId)
                : accountRepository.findActiveByUserIdOrdered(userId);

        Map<Long, BigDecimal> balancesByAccountId =
                accountBalanceService.calculateBalancesByAccountId(userId, accounts);
        Set<Long> accountIdsWithTransactions =
                transactionPresenceProvider.findAccountIdsWithTransactions(userId);

        List<AccountWithBalanceResponse> accountResponses = accounts.stream()
                .map(account -> AccountWithBalanceResponse.from(
                        account,
                        balancesByAccountId.get(account.getId()),
                        accountIdsWithTransactions.contains(account.getId())))
                .toList();

        AccountSummaryResponse summary = accountBalanceService.calculateSummary(
                accounts,
                balancesByAccountId,
                Currency.COP);

        return new AccountsListResponse(accountResponses, summary);
    }

    @Transactional
    public AccountResponse createAccount(Long userId, CreateAccountRequest request) {
        verifyActiveUser(userId);

        String normalizedName = normalizeAndValidateName(request.name());
        AccountType type = request.type();
        if (type == null) {
            throw validationError("type: El tipo de cuenta es obligatorio.");
        }

        BigDecimal initialBalance = validateAndNormalizeInitialBalance(request.initialBalance(), type);
        Currency currency = request.currency() != null
                ? request.currency()
                : userSettingsService.getMainCurrency(userId);

        if (accountRepository.existsByUserIdAndArchivedFalseAndNameIgnoreCase(userId, normalizedName)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_NAME_ALREADY_EXISTS",
                    "Ya tienes una cuenta activa con ese nombre. Elige otro nombre.");
        }

        boolean isDefault = !accountRepository.existsByUserIdAndArchivedFalse(userId);
        Account account = new Account(userId, normalizedName, type, currency, initialBalance, isDefault);
        Account saved = accountRepository.save(account);
        return AccountResponse.from(saved);
    }

    @Transactional
    public AccountWithBalanceResponse updateAccount(
            Long userId,
            Long accountId,
            UpdateAccountRequest request) {
        verifyActiveUser(userId);

        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> ApiException.notFound("Cuenta no encontrada."));

        if (request.name() != null) {
            String normalizedName = normalizeAndValidateName(request.name());
            if (!account.isArchived()
                    && accountRepository.existsByUserIdAndArchivedFalseAndNameIgnoreCaseAndIdNot(
                            userId,
                            normalizedName,
                            account.getId())) {
                throw new ApiException(
                        HttpStatus.CONFLICT,
                        "ACCOUNT_NAME_ALREADY_EXISTS",
                        "Ya tienes una cuenta activa con ese nombre. Elige otro nombre.");
            }
            account.rename(normalizedName);
        }

        if (request.type() != null) {
            account.changeType(request.type());
        }

        Account saved = accountRepository.saveAndFlush(account);
        return toWithBalanceResponse(userId, saved);
    }

    @Transactional
    public Optional<DeleteAccountResponse> deleteOrArchiveAccount(Long userId, Long accountId) {
        verifyActiveUser(userId);

        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> ApiException.notFound("Cuenta no encontrada."));

        if (account.isArchived()) {
            return Optional.of(new DeleteAccountResponse(true));
        }

        boolean wasDefault = account.isDefault();
        if (transactionPresenceProvider.hasTransactions(userId, account.getId())) {
            account.archive();
            accountRepository.saveAndFlush(account);
            if (wasDefault) {
                reassignDefaultToOldestActive(userId);
            }
            return Optional.of(new DeleteAccountResponse(true));
        }

        accountRepository.delete(account);
        accountRepository.flush();
        if (wasDefault) {
            reassignDefaultToOldestActive(userId);
        }
        return Optional.empty();
    }

    @Transactional
    public AccountWithBalanceResponse unarchiveAccount(Long userId, Long accountId) {
        verifyActiveUser(userId);

        Account account = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> ApiException.notFound("Cuenta no encontrada."));

        if (!account.isArchived()) {
            return toWithBalanceResponse(userId, account);
        }

        if (accountRepository.existsByUserIdAndArchivedFalseAndNameIgnoreCaseAndIdNot(
                userId,
                account.getName(),
                account.getId())) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_NAME_ALREADY_EXISTS",
                    "Ya tienes una cuenta activa con ese nombre. Renombra la otra cuenta antes de restaurar esta.");
        }

        boolean shouldBecomeDefault = !accountRepository.existsByUserIdAndArchivedFalse(userId);
        account.unarchive(shouldBecomeDefault);
        Account saved = accountRepository.saveAndFlush(account);
        return toWithBalanceResponse(userId, saved);
    }

    @Transactional
    public AccountWithBalanceResponse setDefaultAccount(Long userId, Long accountId) {
        verifyActiveUser(userId);

        Account target = accountRepository.findByIdAndUserId(accountId, userId)
                .orElseThrow(() -> ApiException.notFound("Cuenta no encontrada."));

        if (target.isArchived()) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "ACCOUNT_ARCHIVED",
                    "No puedes marcar una cuenta archivada como predeterminada. Restáurala primero.");
        }

        if (!target.isDefault()) {
            List<Account> userAccounts = accountRepository.findAllByUserId(userId);
            for (Account account : userAccounts) {
                if (!account.getId().equals(target.getId()) && account.isDefault()) {
                    account.markDefault(false);
                }
            }
            accountRepository.saveAll(userAccounts);
            target.markDefault(true);
            target = accountRepository.saveAndFlush(target);
        }

        return toWithBalanceResponse(userId, target);
    }

    private void reassignDefaultToOldestActive(Long userId) {
        List<Account> remainingActive = accountRepository.findActiveByUserIdOrderByOldest(userId);
        if (!remainingActive.isEmpty()) {
            Account oldest = remainingActive.getFirst();
            oldest.markDefault(true);
            accountRepository.saveAndFlush(oldest);
        }
    }

    private AccountWithBalanceResponse toWithBalanceResponse(Long userId, Account account) {
        BigDecimal balance = accountBalanceService
                .calculateBalancesByAccountId(userId, List.of(account))
                .get(account.getId());
        boolean hasTransactions = transactionPresenceProvider.hasTransactions(userId, account.getId());
        return AccountWithBalanceResponse.from(account, balance, hasTransactions);
    }

    private void verifyActiveUser(Long userId) {
        userRepository.findById(userId)
                .filter(user -> user.getStatus() == UserStatus.ACTIVE)
                .orElseThrow(ApiException::unauthorized);
    }

    private String normalizeAndValidateName(String rawName) {
        if (rawName == null) {
            throw validationError("name: Ingresa un nombre para la cuenta.");
        }
        String trimmed = rawName.trim();
        if (trimmed.isEmpty()) {
            throw validationError("name: Ingresa un nombre para la cuenta.");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw validationError("name: El nombre no puede superar los 50 caracteres.");
        }
        return trimmed;
    }

    private BigDecimal validateAndNormalizeInitialBalance(BigDecimal rawBalance, AccountType type) {
        if (rawBalance == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        }
        if (rawBalance.scale() < 0 || rawBalance.scale() > 2) {
            throw validationError(
                    "initialBalance: El saldo inicial debe tener máximo dos decimales y no usar notación científica.");
        }
        if (rawBalance.abs().compareTo(MAX_INITIAL_BALANCE) > 0) {
            throw validationError("initialBalance: El saldo inicial supera el límite permitido.");
        }
        if (rawBalance.compareTo(BigDecimal.ZERO) < 0 && type != AccountType.CARD) {
            throw validationError(
                    "initialBalance: Solo las cuentas de tipo tarjeta permiten saldo inicial negativo.");
        }
        return rawBalance.setScale(2, RoundingMode.UNNECESSARY);
    }

    private ApiException validationError(String detail) {
        return new ApiException(
                HttpStatus.BAD_REQUEST,
                "VALIDATION_ERROR",
                "Revisa los datos enviados.",
                List.of(detail));
    }
}
