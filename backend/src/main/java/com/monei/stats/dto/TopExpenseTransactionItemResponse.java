package com.monei.stats.dto;

import com.monei.common.Currency;
import com.monei.stats.TopExpenseTransactionRow;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Objects;

/**
 * Elemento del listado de los mayores gastos individuales de un período mensual.
 */
public record TopExpenseTransactionItemResponse(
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

    public TopExpenseTransactionItemResponse {
        amount = (amount == null ? BigDecimal.ZERO : amount).setScale(2, RoundingMode.UNNECESSARY);
    }

    public static TopExpenseTransactionItemResponse from(TopExpenseTransactionRow row) {
        Objects.requireNonNull(row, "row es obligatorio");
        return new TopExpenseTransactionItemResponse(
                row.id(),
                row.amount(),
                row.currency(),
                row.occurredOn(),
                row.note(),
                row.categoryId(),
                row.categoryName(),
                row.categoryColor(),
                row.categoryIcon(),
                row.categoryParentName(),
                row.accountId(),
                row.accountName());
    }
}
