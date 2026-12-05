package com.monei.stats;

import java.math.BigDecimal;

/**
 * Fila agregada de gasto por categoría padre obtenida directamente desde SQL.
 */
public record CategoryExpenseRow(
        Long categoryId,
        String name,
        String color,
        BigDecimal amount) {
}
