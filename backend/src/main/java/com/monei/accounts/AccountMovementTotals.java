package com.monei.accounts;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Totales agregados de movimientos de una cuenta para el cálculo oficial de saldo.
 */
public record AccountMovementTotals(
        BigDecimal income,
        BigDecimal expense,
        BigDecimal incomingTransfers,
        BigDecimal outgoingTransfers) {

    public static final AccountMovementTotals ZERO = new AccountMovementTotals(
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY),
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY),
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY),
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY));

    public AccountMovementTotals {
        income = normalize(income);
        expense = normalize(expense);
        incomingTransfers = normalize(incomingTransfers);
        outgoingTransfers = normalize(outgoingTransfers);
    }

    private static BigDecimal normalize(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY);
    }
}
