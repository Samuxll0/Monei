package com.monei.transactions.dto;

import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.monei.common.validation.Money;
import com.monei.common.validation.StrictMoneyDeserializer;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Carga útil para registrar un movimiento ({@code EXPENSE}, {@code INCOME} o {@code TRANSFER}).
 */
public record CreateTransactionRequest(
        TransactionType type,
        @JsonDeserialize(using = StrictMoneyDeserializer.class)
        @Money
        BigDecimal amount,
        Long accountId,
        Long toAccountId,
        Long categoryId,
        LocalDate occurredOn,
        String note,
        List<String> tags) {
}
