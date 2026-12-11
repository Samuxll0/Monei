package com.monei.nlp;

import java.util.List;

/**
 * Contexto del usuario (cuentas y categorías ya cargadas) para evitar consultas a BD desde el parser.
 */
public record ParserUserContext(
        List<AccountCandidate> accounts,
        List<CategoryCandidate> categories
) {
    public ParserUserContext {
        accounts = accounts == null ? List.of() : List.copyOf(accounts);
        categories = categories == null ? List.of() : List.copyOf(categories);
    }

    public static ParserUserContext empty() {
        return new ParserUserContext(List.of(), List.of());
    }
}
