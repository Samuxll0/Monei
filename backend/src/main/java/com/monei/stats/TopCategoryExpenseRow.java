package com.monei.stats;

import java.math.BigDecimal;

/**
 * Fila agregada de gasto por categoría padre para el ranking de categorías con más gasto.
 */
public record TopCategoryExpenseRow(
        Long categoryId,
        String name,
        String color,
        String icon,
        BigDecimal amount,
        long transactionCount) {
}
