package com.monei.stats.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Elemento del desglose de gastos por categoría padre en un período mensual.
 */
public record ExpenseByCategoryItemResponse(
        Long categoryId,
        List<Long> categoryIds,
        String name,
        String color,
        BigDecimal amount,
        BigDecimal percentage) {

    public ExpenseByCategoryItemResponse {
        categoryIds = categoryIds == null ? List.of() : List.copyOf(categoryIds);
        amount = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.UNNECESSARY);
        percentage = (percentage == null ? BigDecimal.ZERO : percentage).setScale(1, RoundingMode.UNNECESSARY);
    }

    public static ExpenseByCategoryItemResponse of(
            Long categoryId,
            List<Long> categoryIds,
            String name,
            String color,
            BigDecimal amount,
            BigDecimal percentage) {
        return new ExpenseByCategoryItemResponse(categoryId, categoryIds, name, color, amount, percentage);
    }
}
