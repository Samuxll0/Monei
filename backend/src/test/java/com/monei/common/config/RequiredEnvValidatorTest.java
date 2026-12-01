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
    void passesWhenRequiredVariablesArePresent() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("monei.env.required[0]", "MONEI_API_PORT")
                .withProperty("MONEI_API_PORT", "8080");

        assertThatCode(() -> validator.validate(environment)).doesNotThrowAnyException();
    }
}
