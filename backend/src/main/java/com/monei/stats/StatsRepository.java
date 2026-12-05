package com.monei.stats;

import com.monei.common.Currency;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.EnumMap;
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
}
