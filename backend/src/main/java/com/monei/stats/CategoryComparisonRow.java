package com.monei.stats;

import java.math.BigDecimal;

/**
 * Proyección agregada de gastos por categoría padre en el mes actual y el mes anterior.
 */
record CategoryComparisonRow(
        Long categoryId,
        String name,
        String color,
        BigDecimal currentAmount,
        BigDecimal previousAmount) {
}
