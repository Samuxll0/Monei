package com.monei.accounts.dto;

import com.monei.accounts.Account;
import com.monei.accounts.AccountType;
import com.monei.common.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * Representación pública de una cuenta del usuario autenticado.
 */
public record AccountResponse(
        Long id,
        String name,
        AccountType type,
        Currency currency,
        BigDecimal initialBalance,
        boolean archived,
        boolean isDefault,
        Instant createdAt,
        Instant updatedAt) {

    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId(),
                account.getName(),
                account.getType(),
                account.getCurrency(),
                account.getInitialBalance().setScale(2, RoundingMode.UNNECESSARY),
                account.isArchived(),
                account.isDefault(),
                account.getCreatedAt(),
                account.getUpdatedAt());
    }
}
