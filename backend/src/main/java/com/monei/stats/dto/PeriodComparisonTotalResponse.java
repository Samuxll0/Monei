package com.monei.stats.dto;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Fila de total del comparativo de gastos entre el mes elegido y el mes anterior.
 */
public record PeriodComparisonTotalResponse(
        BigDecimal current,
        BigDecimal previous,
        BigDecimal differenceAmount,
        BigDecimal differencePercentage) {

    public PeriodComparisonTotalResponse {
        current = (current == null ? BigDecimal.ZERO : current).setScale(2, RoundingMode.UNNECESSARY);
        previous = (previous == null ? BigDecimal.ZERO : previous).setScale(2, RoundingMode.UNNECESSARY);
        differenceAmount = (differenceAmount == null ? BigDecimal.ZERO : differenceAmount)
                .setScale(2, RoundingMode.UNNECESSARY);
        differencePercentage = differencePercentage == null
                ? null
                : differencePercentage.setScale(1, RoundingMode.UNNECESSARY);
    }

    public static PeriodComparisonTotalResponse of(
            BigDecimal current,
            BigDecimal previous,
            BigDecimal differenceAmount,
            BigDecimal differencePercentage) {
        return new PeriodComparisonTotalResponse(current, previous, differenceAmount, differencePercentage);
    }
}
