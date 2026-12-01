package com.monei.common.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class RequiredEnvValidatorTest {

    private final RequiredEnvValidator validator = new RequiredEnvValidator();

    @Test
    void failsWithClearMessageNamingMissingVariable() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("monei.env.required[0]", "MONEI_API_PORT");

        assertThatThrownBy(() -> validator.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MONEI_API_PORT");
    }

    @Test
    void failsWithClearMessageWhenDatabaseEnvVariableIsMissing() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("monei.env.required[0]", "MONEI_API_PORT")
                .withProperty("monei.env.required[1]", "DB_URL")
                .withProperty("monei.env.required[2]", "DB_USER")
                .withProperty("monei.env.required[3]", "DB_PASSWORD")
                .withProperty("MONEI_API_PORT", "8080")
                .withProperty("DB_URL", "jdbc:mysql://localhost:3306/monei");

        assertThatThrownBy(() -> validator.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("DB_USER");
    }

    @Test
    void passesWhenRequiredVariablesArePresent() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("monei.env.required[0]", "MONEI_API_PORT")
                .withProperty("monei.env.required[1]", "DB_URL")
                .withProperty("monei.env.required[2]", "DB_USER")
                .withProperty("monei.env.required[3]", "DB_PASSWORD")
                .withProperty("monei.env.required[4]", "JWT_SECRET")
                .withProperty("MONEI_API_PORT", "8080")
                .withProperty("DB_URL", "jdbc:mysql://localhost:3306/monei")
                .withProperty("DB_USER", "monei")
                .withProperty("DB_PASSWORD", "local-pass")
                .withProperty("JWT_SECRET", "secreto-local-de-al-menos-32-caracteres");

        assertThatCode(() -> validator.validate(environment)).doesNotThrowAnyException();
    }

    @Test
    void failsWithClearMessageWhenJwtSecretIsMissing() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("monei.env.required[0]", "MONEI_API_PORT")
                .withProperty("monei.env.required[1]", "DB_URL")
                .withProperty("monei.env.required[2]", "DB_USER")
                .withProperty("monei.env.required[3]", "DB_PASSWORD")
                .withProperty("monei.env.required[4]", "JWT_SECRET")
                .withProperty("MONEI_API_PORT", "8080")
                .withProperty("DB_URL", "jdbc:mysql://localhost:3306/monei")
                .withProperty("DB_USER", "monei")
                .withProperty("DB_PASSWORD", "local-pass");

        assertThatThrownBy(() -> validator.validate(environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET");
    }
}
