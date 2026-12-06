package com.monei.stats.dto;

import com.monei.stats.TopCategoryExpenseRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Elemento del listado de las categorías con más gasto en un período mensual.
 */
public record TopExpenseCategoryItemResponse(
        Long categoryId,
        String name,
        String color,
        String icon,
        BigDecimal amount,
        long transactionCount) {

    public TopExpenseCategoryItemResponse {
        amount = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.UNNECESSARY);
    }

    public static TopExpenseCategoryItemResponse from(TopCategoryExpenseRow row) {
        Objects.requireNonNull(row, "row es obligatorio");
        return new TopExpenseCategoryItemResponse(
                row.categoryId(),
                row.name(),
                row.color(),
                row.icon(),
                row.amount(),
                row.transactionCount());
    }
}
