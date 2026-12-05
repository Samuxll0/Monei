package com.monei.transactions.dto;

import com.monei.common.Currency;
import com.monei.tags.dto.TagResponse;
import com.monei.transactions.TransactionSource;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Representación pública de un movimiento registrado del usuario autenticado.
 */
public record TransactionResponse(
        Long id,
        TransactionType type,
        Long accountId,
        String accountName,
        BigDecimal accountBalance,
        Long toAccountId,
        String toAccountName,
        BigDecimal toAccountBalance,
        Long categoryId,
        String categoryName,
        String categoryColor,
        String categoryIcon,
        BigDecimal amount,
        Currency currency,
        LocalDate occurredOn,
        String note,
        TransactionSource source,
        List<TagResponse> tags,
        Instant createdAt,
        Boolean accountArchived,
        Boolean toAccountArchived,
        Long categoryParentId,
        String categoryParentName) {

    public TransactionResponse(
            Long id,
            TransactionType type,
            Long accountId,
            String accountName,
            BigDecimal accountBalance,
            Long toAccountId,
            String toAccountName,
            BigDecimal toAccountBalance,
            Long categoryId,
            String categoryName,
            String categoryColor,
            String categoryIcon,
            BigDecimal amount,
            Currency currency,
            LocalDate occurredOn,
            String note,
            TransactionSource source,
            List<TagResponse> tags,
            Instant createdAt) {
        this(
                id,
                type,
                accountId,
                accountName,
                accountBalance,
                toAccountId,
                toAccountName,
                toAccountBalance,
                categoryId,
                categoryName,
                categoryColor,
                categoryIcon,
                amount,
                currency,
                occurredOn,
                note,
                source,
                tags,
                createdAt,
                null,
                null,
                null,
                null);
    }
}
