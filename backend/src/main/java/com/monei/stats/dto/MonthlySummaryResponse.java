package com.monei.stats.dto;

import com.monei.common.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;

/**
 * Resumen financiero de ingresos, gastos y balance de un período mensual.
 */
public record MonthlySummaryResponse(
        LocalDate periodStart,
        LocalDate periodEnd,
        BigDecimal income,
        BigDecimal expense,
        BigDecimal balance,
        Currency currency) {

    public static MonthlySummaryResponse of(
            LocalDate periodStart,
            LocalDate periodEnd,
            BigDecimal income,
            BigDecimal expense,
            Currency currency) {
        BigDecimal safeIncome = (income == null ? BigDecimal.ZERO : income)
                .setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal safeExpense = (expense == null ? BigDecimal.ZERO : expense)
                .setScale(2, RoundingMode.UNNECESSARY);
        BigDecimal balance = safeIncome.subtract(safeExpense);
        return new MonthlySummaryResponse(periodStart, periodEnd, safeIncome, safeExpense, balance, currency);
    }
}
