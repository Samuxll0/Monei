package com.monei.accounts.dto;

import com.monei.accounts.AccountType;

/**
 * Datos permitidos para editar una cuenta existente; ignora saldo inicial y moneda.
 */
public record UpdateAccountRequest(
        String name,
        AccountType type) {
}
