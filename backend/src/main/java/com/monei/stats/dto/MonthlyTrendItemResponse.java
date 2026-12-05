package com.monei.stats.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Totales de ingresos y gastos de un mes dentro de la tendencia mensual.
 */
public record MonthlyTrendItemResponse(
        String month,
        BigDecimal income,
        BigDecimal expense) {

    public MonthlyTrendItemResponse {
        Objects.requireNonNull(month, "month es obligatorio");
        income = (income == null ? BigDecimal.ZERO : income).setScale(2, RoundingMode.UNNECESSARY);
        expense = (expense == null ? BigDecimal.ZERO : expense).setScale(2, RoundingMode.UNNECESSARY);
    }

    public static MonthlyTrendItemResponse of(YearMonth month, BigDecimal income, BigDecimal expense) {
        Objects.requireNonNull(month, "month es obligatorio");
        return new MonthlyTrendItemResponse(month.toString(), income, expense);
    }
}
