package com.monei.accounts;

import java.util.Map;

/**
 * Proveedor de totales agregados de movimientos por cuenta para un usuario.
 */
public interface AccountMovementTotalsProvider {

    Map<Long, AccountMovementTotals> findTotalsByUserId(Long userId);
}
