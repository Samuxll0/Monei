package com.monei.transactions.dto;

import java.util.List;

/**
 * Respuesta paginada estándar para la lista de movimientos, junto con los totales del conjunto filtrado.
 */
public record PagedTransactionsResponse(
        List<TransactionResponse> content,
        int page,
        int size,
        long totalElements,
        boolean hasNext,
        TransactionTotalsResponse totals) {
}
