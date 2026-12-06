package com.monei.stats.dto;

import java.util.List;

/**
 * Respuesta de mayores gastos del período con los top 5 movimientos y top 5 categorías.
 */
public record TopExpensesResponse(
        List<TopExpenseTransactionItemResponse> topTransactions,
        List<TopExpenseCategoryItemResponse> topCategories) {

    public TopExpensesResponse {
        topTransactions = topTransactions == null ? List.of() : List.copyOf(topTransactions);
        topCategories = topCategories == null ? List.of() : List.copyOf(topCategories);
    }
}
