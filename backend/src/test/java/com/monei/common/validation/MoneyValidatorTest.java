package com.monei.common.validation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.math.BigDecimal;
import java.util.Set;
import org.junit.jupiter.api.Test;

class MoneyValidatorTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
    private final ObjectMapper objectMapper = new ObjectMapper();

    private record MoneyPayload(
            @JsonDeserialize(using = StrictMoneyDeserializer.class)
            @Money
            BigDecimal amount) {
    }

    @Test
    void acceptsValidPositiveDecimalsUpToTwoFractionDigitsUnderOneTrillion() {
        for (String valid : new String[] {"0.01", "0.10", "1", "20000", "20000.50", "999999999999.99"}) {
            Set<ConstraintViolation<MoneyPayload>> violations =
                    validator.validate(new MoneyPayload(new BigDecimal(valid)));
            assertThat(violations).as("monto válido %s", valid).isEmpty();
        }
    }

    @Test
    void rejectsNullZeroNegativeMoreThanTwoDecimalsAndOneTrillionOrMore() {
        assertInvalid(null);
        for (String invalid : new String[] {
            "0", "0.00", "-0.01", "-500.00", "12.345", "12.300", "1000000000000", "9999999999999.99"
        }) {
            assertInvalid(new BigDecimal(invalid));
        }
    }

    @Test
    void addsExactDecimalsWithoutFloatingPointError() {
        BigDecimal sum = new BigDecimal("0.10").add(new BigDecimal("0.20"));
        assertThat(sum).isEqualByComparingTo("0.30");
        assertThat(sum.toPlainString()).isEqualTo("0.30");
    }

    @Test
    void strictDeserializerAcceptsExactJsonNumbersAndStringsAndRejectsScientificNotationOrLetters()
            throws JsonProcessingException {
        MoneyPayload fromNumber = objectMapper.readValue("{\"amount\": 20000.50}", MoneyPayload.class);
        assertThat(fromNumber.amount()).isEqualByComparingTo("20000.50");

        MoneyPayload fromString = objectMapper.readValue("{\"amount\": \"20000.50\"}", MoneyPayload.class);
        assertThat(fromString.amount()).isEqualByComparingTo("20000.50");

        for (String badJson : new String[] {
            "{\"amount\": 1e5}",
            "{\"amount\": \"1e5\"}",
            "{\"amount\": \"1E3\"}",
            "{\"amount\": \"abc\"}",
            "{\"amount\": \"$200\"}",
            "{\"amount\": \"20,50\"}"
        }) {
            assertThatThrownBy(() -> objectMapper.readValue(badJson, MoneyPayload.class))
                    .as("JSON inválido %s", badJson)
                    .isInstanceOf(JsonProcessingException.class);
        }
    }

    private void assertInvalid(BigDecimal amount) {
        Set<ConstraintViolation<MoneyPayload>> violations = validator.validate(new MoneyPayload(amount));
        assertThat(violations).as("monto inválido %s", amount).isNotEmpty();
    }
}
