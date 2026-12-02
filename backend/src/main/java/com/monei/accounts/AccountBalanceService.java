package com.monei.accounts;

import com.monei.accounts.dto.AccountSummaryResponse;
import com.monei.common.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * Única fuente oficial de cálculo de saldo de cuentas en Monei.
 *
 * <p>Fórmula oficial:
 * {@code saldo = saldo inicial + ingresos - gastos + transferencias entrantes - transferencias salientes}.
 */
@Service
public class AccountBalanceService {

    private final AccountMovementTotalsProvider movementTotalsProvider;

    public AccountBalanceService(AccountMovementTotalsProvider movementTotalsProvider) {
        this.movementTotalsProvider = movementTotalsProvider;
    }

    /**
     * Calcula el saldo oficial de una cuenta con aritmética exacta {@link BigDecimal}:
     * {@code saldo = saldo inicial + ingresos - gastos + transferencias entrantes - transferencias salientes}.
     */
    public BigDecimal calculateBalance(BigDecimal initialBalance, AccountMovementTotals movementTotals) {
        BigDecimal safeInitial = initialBalance != null ? initialBalance : BigDecimal.ZERO;
        AccountMovementTotals safeTotals = movementTotals != null ? movementTotals : AccountMovementTotals.ZERO;

        return safeInitial
                .add(safeTotals.income())
                .subtract(safeTotals.expense())
                .add(safeTotals.incomingTransfers())
                .subtract(safeTotals.outgoingTransfers())
                .setScale(2, RoundingMode.UNNECESSARY);
    }

    public Map<Long, BigDecimal> calculateBalancesByAccountId(Long userId, List<Account> accounts) {
        if (accounts.isEmpty()) {
            return Map.of();
        }
        Map<Long, AccountMovementTotals> totalsByAccountId = movementTotalsProvider.findTotalsByUserId(userId);
        Map<Long, BigDecimal> balances = new LinkedHashMap<>(accounts.size());
        for (Account account : accounts) {
            AccountMovementTotals totals = totalsByAccountId.getOrDefault(account.getId(), AccountMovementTotals.ZERO);
            balances.put(account.getId(), calculateBalance(account.getInitialBalance(), totals));
        }
        return balances;
    }

    public AccountSummaryResponse calculateSummary(
            List<Account> accounts,
            Map<Long, BigDecimal> balancesByAccountId,
            Currency mainCurrency) {
        Currency effectiveCurrency = mainCurrency != null ? mainCurrency : Currency.COP;
        BigDecimal totalBalance = BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
        boolean hasMultipleCurrencies = false;

        for (Account account : accounts) {
            if (account.isArchived()) {
                continue;
            }
            if (account.getCurrency() != effectiveCurrency) {
                hasMultipleCurrencies = true;
                continue;
            }
            BigDecimal balance = balancesByAccountId.getOrDefault(
                    account.getId(),
                    account.getInitialBalance().setScale(2, RoundingMode.UNNECESSARY));
            totalBalance = totalBalance.add(balance);
        }

        String warning = hasMultipleCurrencies
                ? "El total incluye solo cuentas en " + effectiveCurrency
                        + ". Tienes cuentas en otras monedas que no se suman sin conversión."
                : null;

        return new AccountSummaryResponse(
                totalBalance.setScale(2, RoundingMode.UNNECESSARY),
                effectiveCurrency,
                hasMultipleCurrencies,
                warning);
    }
}
