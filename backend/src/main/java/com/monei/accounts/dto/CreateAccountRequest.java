package com.monei.accounts.dto;

import com.monei.accounts.AccountType;
import com.monei.common.Currency;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;

/**
 * Datos de entrada para crear una cuenta financiera.
 */
public record CreateAccountRequest(
        String name,
        @NotNull(message = "El tipo de cuenta es obligatorio.")
        AccountType type,
        BigDecimal initialBalance,
        Currency currency) {
}
