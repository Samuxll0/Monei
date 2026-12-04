package com.monei.transactions;

import com.monei.accounts.AccountMovementTotals;
import com.monei.accounts.AccountMovementTotalsProvider;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Calcula totales reales de movimientos por cuenta desde la tabla {@code transactions}.
 */
@Component
public class JdbcAccountMovementTotalsProvider implements AccountMovementTotalsProvider {

    private static final String TOTALS_SQL = """
            SELECT account_id AS acct_id,
                   COALESCE(SUM(CASE WHEN type = 'INCOME' THEN amount ELSE 0 END), 0) AS income,
                   COALESCE(SUM(CASE WHEN type = 'EXPENSE' THEN amount ELSE 0 END), 0) AS expense,
                   0 AS incoming_transfers,
                   COALESCE(SUM(CASE WHEN type = 'TRANSFER' THEN amount ELSE 0 END), 0) AS outgoing_transfers
            FROM transactions
            WHERE user_id = ?
            GROUP BY account_id
            UNION ALL
            SELECT to_account_id AS acct_id,
                   0 AS income,
                   0 AS expense,
                   COALESCE(SUM(amount), 0) AS incoming_transfers,
                   0 AS outgoing_transfers
            FROM transactions
            WHERE user_id = ? AND type = 'TRANSFER' AND to_account_id IS NOT NULL
            GROUP BY to_account_id
            """;

    private final JdbcTemplate jdbcTemplate;

    public JdbcAccountMovementTotalsProvider(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Map<Long, AccountMovementTotals> findTotalsByUserId(Long userId) {
        Map<Long, AccountMovementTotals> totalsByAccountId = new HashMap<>();
        jdbcTemplate.query(TOTALS_SQL, rs -> {
            Long accountId = rs.getLong("acct_id");
            AccountMovementTotals rowTotals = new AccountMovementTotals(
                    rs.getBigDecimal("income"),
                    rs.getBigDecimal("expense"),
                    rs.getBigDecimal("incoming_transfers"),
                    rs.getBigDecimal("outgoing_transfers"));
            totalsByAccountId.merge(accountId, rowTotals, JdbcAccountMovementTotalsProvider::mergeTotals);
        }, userId, userId);
        return totalsByAccountId;
    }

    private static AccountMovementTotals mergeTotals(AccountMovementTotals first, AccountMovementTotals second) {
        return new AccountMovementTotals(
                add(first.income(), second.income()),
                add(first.expense(), second.expense()),
                add(first.incomingTransfers(), second.incomingTransfers()),
                add(first.outgoingTransfers(), second.outgoingTransfers()));
    }

    private static BigDecimal add(BigDecimal first, BigDecimal second) {
        return (first == null ? BigDecimal.ZERO : first).add(second == null ? BigDecimal.ZERO : second);
    }
}
