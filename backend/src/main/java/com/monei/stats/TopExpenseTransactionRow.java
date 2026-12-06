package com.monei.stats;

import com.monei.common.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Fila de gasto individual obtenida directamente desde SQL para el ranking de mayores gastos.
 */
public record TopExpenseTransactionRow(
        Long id,
        BigDecimal amount,
        Currency currency,
        LocalDate occurredOn,
        String note,
        Long categoryId,
        String categoryName,
        String categoryColor,
        String categoryIcon,
        String categoryParentName,
        Long accountId,
        String accountName) {
}
