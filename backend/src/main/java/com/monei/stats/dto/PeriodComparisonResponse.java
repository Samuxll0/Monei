package com.monei.stats.dto;

import java.util.List;
import java.util.Objects;

/**
 * Comparativo mensual de gastos por categoría padre contra el período inmediatamente anterior.
 */
public record PeriodComparisonResponse(
        String currentMonth,
        String previousMonth,
        List<CategoryComparisonItemResponse> categories,
        PeriodComparisonTotalResponse total) {

    public PeriodComparisonResponse {
        Objects.requireNonNull(currentMonth, "currentMonth es obligatorio");
        Objects.requireNonNull(previousMonth, "previousMonth es obligatorio");
        Objects.requireNonNull(total, "total es obligatorio");
        categories = categories == null ? List.of() : List.copyOf(categories);
    }
}
