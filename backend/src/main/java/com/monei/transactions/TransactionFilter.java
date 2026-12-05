package com.monei.transactions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Criterios opcionales para filtrar el listado de movimientos del usuario autenticado.
 */
public record TransactionFilter(
        LocalDate from,
        LocalDate to,
        List<Long> categoryIds,
        List<Long> accountIds,
        TransactionType type,
        BigDecimal minAmount,
        BigDecimal maxAmount,
        String q) {

    public static final TransactionFilter EMPTY =
            new TransactionFilter(null, null, List.of(), List.of(), null, null, null, null);
}
