package com.monei.stats.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Elemento del comparativo mensual de gastos por categoría padre.
 */
public record CategoryComparisonItemResponse(
        Long categoryId,
        String name,
        String color,
        BigDecimal current,
        BigDecimal previous,
        BigDecimal differenceAmount,
        BigDecimal differencePercentage) {

    public CategoryComparisonItemResponse {
        Objects.requireNonNull(categoryId, "categoryId es obligatorio");
        Objects.requireNonNull(name, "name es obligatorio");
        current = (current == null ? BigDecimal.ZERO : current).setScale(2, RoundingMode.UNNECESSARY);
        previous = (previous == null ? BigDecimal.ZERO : previous).setScale(2, RoundingMode.UNNECESSARY);
        differenceAmount = (differenceAmount == null ? BigDecimal.ZERO : differenceAmount)
                .setScale(2, RoundingMode.UNNECESSARY);
        differencePercentage = differencePercentage == null
                ? null
                : differencePercentage.setScale(1, RoundingMode.UNNECESSARY);
    }

    public static CategoryComparisonItemResponse of(
            Long categoryId,
            String name,
            String color,
            BigDecimal current,
            BigDecimal previous,
            BigDecimal differenceAmount,
            BigDecimal differencePercentage) {
        return new CategoryComparisonItemResponse(
                categoryId,
                name,
                color,
                current,
                previous,
                differenceAmount,
                differencePercentage);
    }
}
