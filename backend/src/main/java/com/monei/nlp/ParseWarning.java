package com.monei.nlp;

import java.util.Objects;

/**
 * Aviso estructurado de una suposición aplicada durante el parseo para informar al usuario.
 */
public record ParseWarning(
        ParseAssumptionCode code,
        String message
) {
    public ParseWarning {
        Objects.requireNonNull(code, "code no puede ser nulo");
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message no puede estar vacío");
        }
    }
}
