package com.monei.nlp;

import com.monei.transactions.TransactionType;
import java.util.Objects;

/**
 * Resultado de detección de tipo de movimiento en texto libre.
 */
public record DetectedType(
        TransactionType type,
        boolean assumed,
        boolean ambiguous
) {
    public DetectedType {
        Objects.requireNonNull(type, "type no puede ser nulo");
        if (type != TransactionType.EXPENSE && type != TransactionType.INCOME) {
            throw new IllegalArgumentException("Solo se soportan tipos EXPENSE o INCOME");
        }
    }
}
