package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class PhoneNumberNormalizerTest {

    static Stream<Arguments> validPhoneNumbers() {
        return Stream.of(
                Arguments.of("+573001234567", "+573001234567"),
                Arguments.of("+57 300 123 4567", "+573001234567"),
                Arguments.of("+57 (300) 123-4567", "+573001234567"),
                Arguments.of("3001234567", "+573001234567"),
                Arguments.of("300 123 4567", "+573001234567"),
                Arguments.of("300-123-4567", "+573001234567"),
                Arguments.of("573001234567", "+573001234567"),
                Arguments.of("57 300-123-4567", "+573001234567"),
                Arguments.of("0057 300 123 4567", "+573001234567"),
                Arguments.of("+1 (415) 555-2671", "+14155552671"));
    }

    @ParameterizedTest(name = "[{0}] -> [{1}]")
    @MethodSource("validPhoneNumbers")
    void normalizaTelefonosAFormatoE164(String rawPhone, String expectedE164) {
        assertThat(PhoneNumberNormalizer.normalizeToE164(rawPhone)).isEqualTo(expectedE164);
    }

    @ParameterizedTest(name = "rechaza inválido: [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {
        "   ",
        "abc",
        "12345",
        "2001234567",
        "+0123456789",
        "+573001234567890123"
    })
    void rechazaFormatosDeTelefonoInvalidos(String rawPhone) {
        assertThatThrownBy(() -> PhoneNumberNormalizer.normalizeToE164(rawPhone))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void enmascaraTelefonoParaLogsSinExponerNumeroCompleto() {
        String masked = PhoneNumberNormalizer.mask("+573001234567");
        assertThat(masked).isEqualTo("+57***4567");
        assertThat(masked).doesNotContain("3001234567");
        assertThat(PhoneNumberNormalizer.mask(null)).isEqualTo("***");
        assertThat(PhoneNumberNormalizer.mask("123")).isEqualTo("***");
    }
}
