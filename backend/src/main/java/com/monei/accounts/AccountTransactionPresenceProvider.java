package com.monei.accounts;

import java.util.Set;

/**
 * Consulta si las cuentas de un usuario tienen movimientos asociados.
 */
public interface AccountTransactionPresenceProvider {

    boolean hasTransactions(Long userId, Long accountId);

    Set<Long> findAccountIdsWithTransactions(Long userId);
}
