package com.monei.accounts.dto;

import java.util.List;

/**
 * Respuesta del listado de cuentas con sus saldos actuales y el resumen total.
 */
public record AccountsListResponse(
        List<AccountWithBalanceResponse> accounts,
        AccountSummaryResponse summary) {
}
