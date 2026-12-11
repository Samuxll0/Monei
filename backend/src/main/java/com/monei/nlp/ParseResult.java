package com.monei.nlp;

import java.util.List;
import java.util.Objects;

/**
 * Resultado sellado de {@link MessageParser}: o un movimiento interpretado con sus avisos, o un
 * error claro con ejemplos que nunca guarda datos.
 */
public sealed interface ParseResult permits ParseResult.Parsed, ParseResult.NotUnderstood {

    record Parsed(
            ParsedTransaction transaction,
            List<ParseWarning> warnings
    ) implements ParseResult {
        public Parsed {
            Objects.requireNonNull(transaction, "transaction no puede ser nulo");
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
        }
    }

    record NotUnderstood(
            NotUnderstoodReason reason,
            String message,
            List<String> examples
    ) implements ParseResult {
        public NotUnderstood {
            Objects.requireNonNull(reason, "reason no puede ser nulo");
            if (message == null || message.isBlank()) {
                throw new IllegalArgumentException("message no puede estar vacío");
            }
            examples = examples == null ? List.of() : List.copyOf(examples);
        }
    }
}
