package com.monei.accounts.dto;

import com.monei.accounts.Account;
import com.monei.accounts.AccountType;
import com.monei.common.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Representación de una cuenta con su saldo actual calculado por el backend.
 */
public record AccountWithBalanceResponse(
        Long id,
        String name,
        AccountType type,
        Currency currency,
        BigDecimal initialBalance,
        BigDecimal balance,
        boolean archived,
        boolean isDefault,
        boolean hasTransactions,
        Instant createdAt,
        Instant updatedAt) {

    public static AccountWithBalanceResponse from(
            Account account,
            BigDecimal balance,
            boolean hasTransactions) {
        return new AccountWithBalanceResponse(
                account.getId(),
                account.getName(),
                account.getType(),
                account.getCurrency(),
                account.getInitialBalance().setScale(2, RoundingMode.UNNECESSARY),
                balance.setScale(2, RoundingMode.UNNECESSARY),
                account.isArchived(),
                account.isDefault(),
                hasTransactions,
                account.getCreatedAt(),
                account.getUpdatedAt());
    }
}
