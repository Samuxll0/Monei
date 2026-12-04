package com.monei.transactions.dto;

import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Carga útil para registrar un movimiento (en HU-5.1 únicamente gastos {@code EXPENSE}).
 */
public record CreateTransactionRequest(
        TransactionType type,
        BigDecimal amount,
        Long accountId,
        Long categoryId,
        LocalDate occurredOn,
        String note,
        List<String> tags) {
}
