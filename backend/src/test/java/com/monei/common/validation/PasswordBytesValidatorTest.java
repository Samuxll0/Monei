package com.monei.common.validation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PasswordBytesValidatorTest {

    private final PasswordBytesValidator validator = new PasswordBytesValidator();

    @Test
    void rejectsPasswordsShorterThanEightCharacters() {
        assertThat(validator.isValid("abc1234", null)).isFalse();
        assertThat(validator.isValid("", null)).isFalse();
        assertThat(validator.isValid(null, null)).isFalse();
    }

    @Test
    void acceptsPasswordWithinEightCharactersAndSeventyTwoBytes() {
        assertThat(validator.isValid("ClaveSegura1", null)).isTrue();
        assertThat(validator.isValid("a".repeat(72), null)).isTrue();
    }

    @Test
    void rejectsPasswordExceedingSeventyTwoUtf8Bytes() {
        assertThat(validator.isValid("a".repeat(73), null)).isFalse();
        assertThat(validator.isValid("á".repeat(37), null)).isFalse();
    }
}
