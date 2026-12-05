package com.monei.transactions.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Totales agregados de todo el conjunto filtrado de movimientos (excluyendo transferencias).
 */
public record TransactionTotalsResponse(
        BigDecimal income,
        BigDecimal expense,
        BigDecimal net) {

    public static final TransactionTotalsResponse ZERO = new TransactionTotalsResponse(
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY),
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY),
            BigDecimal.ZERO.setScale(2, RoundingMode.UNNECESSARY));

    public static TransactionTotalsResponse of(BigDecimal income, BigDecimal expense) {
        BigDecimal safeIncome = (income == null ? BigDecimal.ZERO : income)
                .setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal safeExpense = (expense == null ? BigDecimal.ZERO : expense)
                .setScale(2, RoundingMode.UNNECESSARY);
        return new TransactionTotalsResponse(safeIncome, safeExpense, safeIncome.subtract(safeExpense));
    }
}
