package com.monei;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class DatabaseMigrationIT extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void flywayAppliesInitialMigrationWithExpectedTablesAndCollation() {
        Integer appliedCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1",
                Integer.class);
        assertThat(appliedCount).isEqualTo(1);

        List<Map<String, Object>> tables = jdbcTemplate.queryForList(
                """
                SELECT TABLE_NAME, ENGINE, TABLE_COLLATION
                FROM INFORMATION_SCHEMA.TABLES
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('users', 'accounts', 'transactions')
                ORDER BY TABLE_NAME
                """);

        assertThat(tables).hasSize(3);
        assertThat(tables)
                .extracting(row -> row.get("TABLE_NAME"))
                .containsExactly("accounts", "transactions", "users");
        assertThat(tables).allSatisfy(row -> {
            assertThat(row.get("ENGINE")).isEqualTo("InnoDB");
            assertThat(row.get("TABLE_COLLATION")).isEqualTo("utf8mb4_0900_ai_ci");
        });
    }

    @Test
    void accountsAndTransactionsHaveCurrencyAndDecimalMonetaryColumns() {
        List<Map<String, Object>> currencyColumns = jdbcTemplate.queryForList(
                """
                SELECT TABLE_NAME, DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, IS_NULLABLE, COLUMN_DEFAULT
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND TABLE_NAME IN ('accounts', 'transactions')
                  AND COLUMN_NAME = 'currency'
                ORDER BY TABLE_NAME
                """);

        assertThat(currencyColumns).hasSize(2);
        assertThat(currencyColumns).allSatisfy(col -> {
            assertThat(col.get("DATA_TYPE")).isEqualTo("char");
            assertThat(((Number) col.get("CHARACTER_MAXIMUM_LENGTH")).intValue()).isEqualTo(3);
            assertThat(col.get("IS_NULLABLE")).isEqualTo("NO");
            assertThat(col.get("COLUMN_DEFAULT")).isEqualTo("COP");
        });

        List<Map<String, Object>> moneyColumns = jdbcTemplate.queryForList(
                """
                SELECT TABLE_NAME, COLUMN_NAME, DATA_TYPE, NUMERIC_PRECISION, NUMERIC_SCALE
                FROM INFORMATION_SCHEMA.COLUMNS
                WHERE TABLE_SCHEMA = DATABASE()
                  AND ((TABLE_NAME = 'accounts' AND COLUMN_NAME = 'initial_balance')
                    OR (TABLE_NAME = 'transactions' AND COLUMN_NAME = 'amount'))
                ORDER BY TABLE_NAME
                """);

        assertThat(moneyColumns).hasSize(2);
        assertThat(moneyColumns).allSatisfy(col -> {
            assertThat(col.get("DATA_TYPE")).isEqualTo("decimal");
            assertThat(((Number) col.get("NUMERIC_PRECISION")).intValue()).isEqualTo(19);
            assertThat(((Number) col.get("NUMERIC_SCALE")).intValue()).isEqualTo(2);
        });
    }

    @Test
    void userIdAndAccountIdForeignKeysExist() {
        Integer fkCount = jdbcTemplate.queryForObject(
                """
                SELECT COUNT(*)
                FROM INFORMATION_SCHEMA.KEY_COLUMN_USAGE
                WHERE TABLE_SCHEMA = DATABASE()
                  AND ((TABLE_NAME = 'accounts' AND COLUMN_NAME = 'user_id' AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'id')
                    OR (TABLE_NAME = 'transactions' AND COLUMN_NAME = 'user_id' AND REFERENCED_TABLE_NAME = 'users' AND REFERENCED_COLUMN_NAME = 'id')
                    OR (TABLE_NAME = 'transactions' AND COLUMN_NAME = 'account_id' AND REFERENCED_TABLE_NAME = 'accounts' AND REFERENCED_COLUMN_NAME = 'id'))
                """,
                Integer.class);

        assertThat(fkCount).isEqualTo(3);
    }
}
