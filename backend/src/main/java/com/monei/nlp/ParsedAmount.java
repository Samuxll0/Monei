package com.monei.nlp;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Monto extraído desde texto libre ya normalizado, conservando su posición exacta y el texto reconocido.
 */
public record ParsedAmount(
        BigDecimal value,
        int startIndex,
        int endIndex,
        String matchedText
) {
    public ParsedAmount {
        Objects.requireNonNull(value, "value no puede ser nulo");
        Objects.requireNonNull(matchedText, "matchedText no puede ser nulo");
        if (startIndex < 0 || endIndex < startIndex) {
            throw new IllegalArgumentException("Rango de índices inválido");
        }
    }
}
