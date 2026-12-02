package com.monei.accounts.dto;

import com.monei.common.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Resumen general del saldo de las cuentas activas en la moneda principal.
 */
public record AccountSummaryResponse(
        BigDecimal totalBalance,
        Currency currency,
        boolean hasMultipleCurrencies,
        String warning) {

    public AccountSummaryResponse {
        totalBalance = (totalBalance != null ? totalBalance : BigDecimal.ZERO)
                .setScale(2, RoundingMode.UNNECESSARY);
    }
}
