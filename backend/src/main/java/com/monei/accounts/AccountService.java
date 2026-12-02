package com.monei.accounts;

import com.monei.accounts.dto.AccountResponse;
import com.monei.accounts.dto.AccountSummaryResponse;
import com.monei.accounts.dto.AccountWithBalanceResponse;
import com.monei.accounts.dto.AccountsListResponse;
import com.monei.accounts.dto.CreateAccountRequest;
import com.monei.accounts.dto.UpdateAccountRequest;
import com.monei.common.Currency;
import com.monei.common.error.ApiException;
import com.monei.users.UserRepository;
import com.monei.users.UserStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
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
    private final UserRepository userRepository;

    public AccountService(
            AccountRepository accountRepository,
            AccountBalanceService accountBalanceService,
            UserRepository userRepository) {
        this.accountRepository = accountRepository;
        this.accountBalanceService = accountBalanceService;
        this.userRepository = userRepository;
    }

    @Transactional(readOnly = true)
    public AccountsListResponse listAccounts(Long userId, boolean includeArchived) {
        verifyActiveUser(userId);

        List<Account> accounts = includeArchived
                ? accountRepository.findAllByUserIdOrdered(userId)
                : accountRepository.findActiveByUserIdOrdered(userId);

        Map<Long, BigDecimal> balancesByAccountId =
                accountBalanceService.calculateBalancesByAccountId(userId, accounts);

        List<AccountWithBalanceResponse> accountResponses = accounts.stream()
                .map(account -> AccountWithBalanceResponse.from(
                        account,
                        balancesByAccountId.get(account.getId())))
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
        Currency currency = request.currency() != null ? request.currency() : Currency.COP;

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
        BigDecimal balance = accountBalanceService
                .calculateBalancesByAccountId(userId, List.of(saved))
                .get(saved.getId());
        return AccountWithBalanceResponse.from(saved, balance);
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
