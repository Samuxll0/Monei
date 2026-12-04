package com.monei.accounts;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Proveedor JDBC para verificar presencia de movimientos por cuenta.
 *
 * <p>Nota para HU-5.1: al añadir la columna {@code to_account_id} en {@code transactions}, ampliar
 * estas consultas para considerar también las cuentas destino de transferencias.
 */
@Component
public class JdbcAccountTransactionPresenceProvider implements AccountTransactionPresenceProvider {

    private final JdbcTemplate jdbcTemplate;

    public JdbcAccountTransactionPresenceProvider(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public boolean hasTransactions(Long userId, Long accountId) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM transactions WHERE user_id = ? AND (account_id = ? OR to_account_id = ?)",
                Integer.class,
                userId,
                accountId,
                accountId);
        return count != null && count > 0;
    }

    @Override
    public Set<Long> findAccountIdsWithTransactions(Long userId) {
        List<Long> ids = jdbcTemplate.queryForList(
                """
                SELECT DISTINCT account_id FROM transactions WHERE user_id = ?
                UNION
                SELECT DISTINCT to_account_id FROM transactions WHERE user_id = ? AND to_account_id IS NOT NULL
                """,
                Long.class,
                userId,
                userId);
        return new HashSet<>(ids);
    }
}
