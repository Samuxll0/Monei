package com.monei.common.period;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Objects;

/**
 * Rango inclusivo de fechas correspondiente a un mes financiero resuelto.
 */
public record DatePeriod(
        YearMonth month,
        LocalDate start,
        LocalDate end) {

    public DatePeriod {
        Objects.requireNonNull(month, "El mes es obligatorio.");
        Objects.requireNonNull(start, "La fecha de inicio es obligatoria.");
        Objects.requireNonNull(end, "La fecha de fin es obligatoria.");
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("La fecha de fin no puede ser anterior a la fecha de inicio.");
        }
    }
}
