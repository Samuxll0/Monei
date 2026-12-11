package com.monei.nlp;

import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Movimiento interpretado desde lenguaje natural listo para mostrarse o registrarse en el dominio.
 */
public record ParsedTransaction(
        TransactionType type,
        BigDecimal amount,
        AccountCandidate account,
        CategoryCandidate category,
        LocalDate occurredOn,
        String note
) {
    public ParsedTransaction {
        Objects.requireNonNull(type, "type no puede ser nulo");
        Objects.requireNonNull(amount, "amount no puede ser nulo");
        Objects.requireNonNull(account, "account no puede ser nulo");
        Objects.requireNonNull(category, "category no puede ser nulo");
        Objects.requireNonNull(occurredOn, "occurredOn no puede ser nulo");
    }
}
