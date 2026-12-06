package com.monei.stats;

import com.monei.common.Currency;
import com.monei.common.period.DatePeriod;
import com.monei.transactions.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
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

    private static final String EXPENSES_COMPARISON_SQL = """
            SELECT
                COALESCE(p.id, c.id) AS category_id,
                COALESCE(p.name, c.name) AS name,
                COALESCE(p.color, c.color) AS color,
                COALESCE(SUM(CASE WHEN t.occurred_on >= ? AND t.occurred_on <= ? THEN t.amount ELSE 0 END), 0) AS current_amount,
                COALESCE(SUM(CASE WHEN t.occurred_on >= ? AND t.occurred_on <= ? THEN t.amount ELSE 0 END), 0) AS previous_amount
            FROM transactions t
            INNER JOIN categories c ON c.id = t.category_id AND c.user_id = t.user_id
            LEFT JOIN categories p ON p.id = c.parent_id AND p.user_id = t.user_id
            WHERE t.user_id = ?
              AND t.type = 'EXPENSE'
              AND t.currency = ?
              AND t.occurred_on >= ?
              AND t.occurred_on <= ?
            GROUP BY COALESCE(p.id, c.id), COALESCE(p.name, c.name), COALESCE(p.color, c.color)
            ORDER BY current_amount DESC, previous_amount DESC, category_id ASC
            """;

    private static final String TOP_EXPENSE_TRANSACTIONS_SQL = """
            SELECT
                t.id,
                t.amount,
                t.currency,
                t.occurred_on,
                t.note,
                c.id AS category_id,
                c.name AS category_name,
                c.color AS category_color,
                c.icon AS category_icon,
                p.name AS category_parent_name,
                a.id AS account_id,
                a.name AS account_name
            FROM transactions t
            INNER JOIN accounts a ON a.id = t.account_id AND a.user_id = t.user_id
            INNER JOIN categories c ON c.id = t.category_id AND c.user_id = t.user_id
            LEFT JOIN categories p ON p.id = c.parent_id AND p.user_id = t.user_id
            WHERE t.user_id = ?
              AND t.type = 'EXPENSE'
              AND t.currency = ?
              AND t.occurred_on >= ?
              AND t.occurred_on <= ?
            ORDER BY t.amount DESC, t.occurred_on DESC, t.id DESC
            LIMIT ?
            """;

    private static final String TOP_EXPENSE_CATEGORIES_SQL = """
            SELECT
                COALESCE(p.id, c.id) AS category_id,
                COALESCE(p.name, c.name) AS name,
                COALESCE(p.color, c.color) AS color,
                COALESCE(p.icon, c.icon) AS icon,
                COALESCE(SUM(t.amount), 0) AS amount,
                COUNT(t.id) AS transaction_count,
                MAX(t.occurred_on) AS last_occurred_on
            FROM transactions t
            INNER JOIN categories c ON c.id = t.category_id AND c.user_id = t.user_id
            LEFT JOIN categories p ON p.id = c.parent_id AND p.user_id = t.user_id
            WHERE t.user_id = ?
              AND t.type = 'EXPENSE'
              AND t.currency = ?
              AND t.occurred_on >= ?
              AND t.occurred_on <= ?
            GROUP BY COALESCE(p.id, c.id), COALESCE(p.name, c.name), COALESCE(p.color, c.color), COALESCE(p.icon, c.icon)
            ORDER BY amount DESC, last_occurred_on DESC, category_id DESC
            LIMIT ?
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

    public Map<YearMonth, Map<TransactionType, BigDecimal>> sumByPeriodAndType(
            Long userId, List<DatePeriod> periods, Currency currency) {
        if (periods == null || periods.isEmpty()) {
            return Map.of();
        }

        LocalDate minStart = periods.stream()
                .map(DatePeriod::start)
                .min(LocalDate::compareTo)
                .orElseThrow();
        LocalDate maxEnd = periods.stream()
                .map(DatePeriod::end)
                .max(LocalDate::compareTo)
                .orElseThrow();

        StringBuilder caseSql = new StringBuilder();
        List<Object> params = new ArrayList<>(periods.size() * 3 + 4);
        for (DatePeriod period : periods) {
            caseSql.append("WHEN occurred_on >= ? AND occurred_on <= ? THEN ? ");
            params.add(period.start());
            params.add(period.end());
            params.add(period.month().toString());
        }
        params.add(userId);
        params.add(minStart);
        params.add(maxEnd);
        params.add(currency.name());

        String sql = """
                SELECT period_month, type, COALESCE(SUM(amount), 0) AS total
                FROM (
                    SELECT
                        CASE
                            %s
                        END AS period_month,
                        type,
                        amount
                    FROM transactions
                    WHERE user_id = ?
                      AND occurred_on >= ?
                      AND occurred_on <= ?
                      AND type IN ('INCOME', 'EXPENSE')
                      AND currency = ?
                ) grouped
                WHERE period_month IS NOT NULL
                GROUP BY period_month, type
                """.formatted(caseSql.toString());

        Map<YearMonth, Map<TransactionType, BigDecimal>> totalsByPeriod = new HashMap<>();
        jdbcTemplate.query(
                sql,
                rs -> {
                    YearMonth periodMonth = YearMonth.parse(rs.getString("period_month"));
                    TransactionType type = TransactionType.valueOf(rs.getString("type"));
                    BigDecimal total = rs.getBigDecimal("total");
                    totalsByPeriod
                            .computeIfAbsent(periodMonth, ignored -> new EnumMap<>(TransactionType.class))
                            .put(type, total);
                },
                params.toArray());
        return totalsByPeriod;
    }

    public List<CategoryComparisonRow> sumExpensesByParentCategoryForComparison(
            Long userId,
            LocalDate currentStart,
            LocalDate currentEnd,
            LocalDate previousStart,
            LocalDate previousEnd,
            Currency currency) {
        LocalDate minStart = previousStart.isBefore(currentStart) ? previousStart : currentStart;
        LocalDate maxEnd = currentEnd.isAfter(previousEnd) ? currentEnd : previousEnd;

        return jdbcTemplate.query(
                EXPENSES_COMPARISON_SQL,
                (rs, rowNum) -> new CategoryComparisonRow(
                        rs.getLong("category_id"),
                        rs.getString("name"),
                        rs.getString("color"),
                        rs.getBigDecimal("current_amount"),
                        rs.getBigDecimal("previous_amount")),
                currentStart,
                currentEnd,
                previousStart,
                previousEnd,
                userId,
                currency.name(),
                minStart,
                maxEnd);
    }

    public List<TopExpenseTransactionRow> findTopExpenseTransactionsForPeriod(
            Long userId, LocalDate periodStart, LocalDate periodEnd, Currency currency, int limit) {
        return jdbcTemplate.query(
                TOP_EXPENSE_TRANSACTIONS_SQL,
                (rs, rowNum) -> new TopExpenseTransactionRow(
                        rs.getLong("id"),
                        rs.getBigDecimal("amount"),
                        Currency.valueOf(rs.getString("currency")),
                        rs.getDate("occurred_on").toLocalDate(),
                        rs.getString("note"),
                        rs.getLong("category_id"),
                        rs.getString("category_name"),
                        rs.getString("category_color"),
                        rs.getString("category_icon"),
                        rs.getString("category_parent_name"),
                        rs.getLong("account_id"),
                        rs.getString("account_name")),
                userId,
                currency.name(),
                periodStart,
                periodEnd,
                limit);
    }

    public List<TopCategoryExpenseRow> findTopExpenseCategoriesForPeriod(
            Long userId, LocalDate periodStart, LocalDate periodEnd, Currency currency, int limit) {
        return jdbcTemplate.query(
                TOP_EXPENSE_CATEGORIES_SQL,
                (rs, rowNum) -> new TopCategoryExpenseRow(
                        rs.getLong("category_id"),
                        rs.getString("name"),
                        rs.getString("color"),
                        rs.getString("icon"),
                        rs.getBigDecimal("amount"),
                        rs.getLong("transaction_count")),
                userId,
                currency.name(),
                periodStart,
                periodEnd,
                limit);
    }
}
