package com.monei.stats;

import com.monei.common.Currency;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Consultas SQL agregadas para estadísticas financieras excluyendo transferencias (RN-04).
 */
@Repository
public class StatsRepository {

    private static final String SUMMARY_SQL = """
            SELECT type, COALESCE(SUM(amount), 0) AS total
            FROM transactions
            WHERE user_id = ?
              AND occurred_on >= ?
              AND occurred_on <= ?
              AND type IN ('INCOME', 'EXPENSE')
              AND currency = ?
            GROUP BY type
            """;

    private static final String EXPENSES_BY_CATEGORY_SQL = """
            SELECT
                COALESCE(p.id, c.id) AS category_id,
                COALESCE(p.name, c.name) AS name,
                COALESCE(p.color, c.color) AS color,
                COALESCE(SUM(t.amount), 0) AS amount
            FROM transactions t
            INNER JOIN categories c ON c.id = t.category_id AND c.user_id = t.user_id
            LEFT JOIN categories p ON p.id = c.parent_id AND p.user_id = t.user_id
            WHERE t.user_id = ?
              AND t.type = 'EXPENSE'
              AND t.currency = ?
              AND t.occurred_on >= ?
              AND t.occurred_on <= ?
            GROUP BY COALESCE(p.id, c.id), COALESCE(p.name, c.name), COALESCE(p.color, c.color)
            ORDER BY amount DESC, category_id ASC
            """;

    private final JdbcTemplate jdbcTemplate;

    public StatsRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Map<TransactionType, BigDecimal> sumByTypeForPeriod(
            Long userId, LocalDate periodStart, LocalDate periodEnd, Currency currency) {
        Map<TransactionType, BigDecimal> totals = new EnumMap<>(TransactionType.class);
        jdbcTemplate.query(
                SUMMARY_SQL,
                rs -> {
                    TransactionType type = TransactionType.valueOf(rs.getString("type"));
                    totals.put(type, rs.getBigDecimal("total"));
                },
                userId,
                periodStart,
                periodEnd,
                currency.name());
        return totals;
    }

    public List<CategoryExpenseRow> sumExpensesByParentCategoryForPeriod(
            Long userId, LocalDate periodStart, LocalDate periodEnd, Currency currency) {
        return jdbcTemplate.query(
                EXPENSES_BY_CATEGORY_SQL,
                (rs, rowNum) -> new CategoryExpenseRow(
                        rs.getLong("category_id"),
                        rs.getString("name"),
                        rs.getString("color"),
                        rs.getBigDecimal("amount")),
                userId,
                currency.name(),
                periodStart,
                periodEnd);
    }
}
