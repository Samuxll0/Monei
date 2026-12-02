package com.monei.categories;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Implementación JDBC para contar y reasignar movimientos en {@code transactions}.
 */
@Component
public class JdbcCategoryTransactionPort implements CategoryTransactionPort {

    private final NamedParameterJdbcTemplate jdbcTemplate;

    public JdbcCategoryTransactionPort(NamedParameterJdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Map<Long, Long> countTransactionsByCategoryId(Long userId) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId);
        return jdbcTemplate.query(
                """
                SELECT category_id, COUNT(*) AS cnt
                FROM transactions
                WHERE user_id = :userId AND category_id IS NOT NULL
                GROUP BY category_id
                """,
                params,
                rs -> {
                    Map<Long, Long> counts = new HashMap<>();
                    while (rs.next()) {
                        counts.put(rs.getLong("category_id"), rs.getLong("cnt"));
                    }
                    return counts;
                });
    }

    @Override
    public long countTransactionsInCategories(Long userId, Collection<Long> categoryIds) {
        if (categoryIds == null || categoryIds.isEmpty()) {
            return 0L;
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("categoryIds", categoryIds);
        Long count = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM transactions
                WHERE user_id = :userId AND category_id IN (:categoryIds)
                """,
                params,
                Long.class);
        return count != null ? count : 0L;
    }

    @Override
    public int reassignTransactions(Long userId, Collection<Long> fromCategoryIds, Long targetCategoryId) {
        if (fromCategoryIds == null || fromCategoryIds.isEmpty()) {
            return 0;
        }
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("targetCategoryId", targetCategoryId)
                .addValue("fromCategoryIds", fromCategoryIds);
        return jdbcTemplate.update(
                """
                UPDATE transactions
                SET category_id = :targetCategoryId, updated_at = UTC_TIMESTAMP(6)
                WHERE user_id = :userId AND category_id IN (:fromCategoryIds)
                """,
                params);
    }
}
