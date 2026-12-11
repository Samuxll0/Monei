package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class AmountExtractorTest {

    private final AmountExtractor extractor = new AmountExtractor();

    static Stream<Arguments> validAmountCases() {
        return Stream.of(
                Arguments.of("20000", new BigDecimal("20000"), "20000"),
                Arguments.of("gasté 20000 en almuerzo", new BigDecimal("20000"), "20000"),
                Arguments.of("20.000", new BigDecimal("20000"), "20.000"),
                Arguments.of("20,000", new BigDecimal("20000"), "20,000"),
                Arguments.of("1,250", new BigDecimal("1250"), "1,250"),
                Arguments.of("1.250.000", new BigDecimal("1250000"), "1.250.000"),
                Arguments.of("$20.000", new BigDecimal("20000"), "$20.000"),
                Arguments.of("almuerzo por $ 20.000", new BigDecimal("20000"), "$ 20.000"),
                Arguments.of("20000.50", new BigDecimal("20000.50"), "20000.50"),
                Arguments.of("20.000,50", new BigDecimal("20000.50"), "20.000,50"),
                Arguments.of("15000.50", new BigDecimal("15000.50"), "15000.50"),
                Arguments.of("20,000.50", new BigDecimal("20000.50"), "20,000.50"),
                Arguments.of("0.30", new BigDecimal("0.30"), "0.30"),
                Arguments.of("0,50", new BigDecimal("0.50"), "0,50"),
                Arguments.of("taxi 20k", new BigDecimal("20000"), "20k"),
                Arguments.of("taxi 20 k", new BigDecimal("20000"), "20 k"),
                Arguments.of("almuerzo 20 mil", new BigDecimal("20000"), "20 mil"),
                Arguments.of("café 1.5k", new BigDecimal("1500"), "1.5k"),
                Arguments.of("café 1,5k", new BigDecimal("1500"), "1,5k"),
                Arguments.of("recibí 1,5 millones", new BigDecimal("1500000"), "1,5 millones"),
                Arguments.of("ahorro 1 millón", new BigDecimal("1000000"), "1 millon"),
                Arguments.of("moto 2 palos", new BigDecimal("2000000"), "2 palos"),
                Arguments.of("arriendo 1 palo", new BigDecimal("1000000"), "1 palo"),
                Arguments.of("compré 3 empanadas por 15000", new BigDecimal("15000"), "15000"),
                Arguments.of("compré 3 empanadas por $15.000", new BigDecimal("15000"), "$15.000"),
                Arguments.of("pagué 25000 pesos por 2 boletas", new BigDecimal("25000"), "25000"),
                Arguments.of("pagué 30000 en 2 cuotas", new BigDecimal("30000"), "30000"),
                Arguments.of("2 cafés de 8000", new BigDecimal("8000"), "8000"),
                Arguments.of("almuerzo 18000 propina 2000", new BigDecimal("18000"), "18000"),
                Arguments.of("compré 2 empanadas por 5000 cop", new BigDecimal("5000"), "5000"),
                Arguments.of("el 3 de diciembre gasté 18.500 en almuerzo", new BigDecimal("18500"), "18.500"),
                Arguments.of("15/04 taxi 12k", new BigDecimal("12000"), "12k"),
                Arguments.of("el 3 gasté 20000", new BigDecimal("20000"), "20000"),
                Arguments.of("03-12-2025 almuerzo 18k", new BigDecimal("18000"), "18k"),
                Arguments.of("20000 almuerzo", new BigDecimal("20000"), "20000"),
                Arguments.of("999999999999.99", new BigDecimal("999999999999.99"), "999999999999.99"));
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @MethodSource("validAmountCases")
    void extraeMontoYPosicionDesdeTextoNormalizado(
            String rawInput, BigDecimal expectedValue, String expectedMatchedText) {
        String normalized = TextNormalizer.normalize(rawInput);

        Optional<ParsedAmount> result = extractor.extract(normalized);

        assertThat(result).isPresent();
        ParsedAmount parsed = result.orElseThrow();
        assertThat(parsed.value()).isEqualByComparingTo(expectedValue);
        assertThat(parsed.value().scale()).isLessThanOrEqualTo(2);
        assertThat(parsed.matchedText()).isEqualTo(expectedMatchedText);
        assertThat(normalized.substring(parsed.startIndex(), parsed.endIndex()))
                .isEqualTo(parsed.matchedText());
    }

    @ParameterizedTest(name = "vacío para: [{0}]")
    @ValueSource(strings = {
        "3 de diciembre",
        "15 de enero de 2026",
        "15/04",
        "2026-04-15",
        "reunión a las 3:30 pm",
        "hola mundo",
        "",
        "   ",
        "gasté 0",
        "gasté 0.00",
        "gasté -15000",
        "-$20.000",
        "1000000000000",
        "1000000 millones",
        "15,1234",
        "1e5",
        "20usd",
        "veinte mil en almuerzo",
        "el 3"
    })
    void devuelveVacioCuandoNoHayMontoValido(String rawInput) {
        String normalized = TextNormalizer.normalize(rawInput);
        assertThat(extractor.extract(normalized)).isEmpty();
    }

    @Test
    void devuelveVacioCuandoEntradaEsNula() {
        assertThat(extractor.extract(null)).isEmpty();
    }

    @Test
    void soportaDiccionarioEditableDeMultiplicadores() {
        AmountExtractor customExtractor = new AmountExtractor(Map.of(
                "luca", BigDecimal.valueOf(1_000),
                "lucas", BigDecimal.valueOf(1_000)));

        String normalized = TextNormalizer.normalize("me prestaron 20 lucas");
        Optional<ParsedAmount> result = customExtractor.extract(normalized);

        assertThat(result).isPresent();
        assertThat(result.orElseThrow().value()).isEqualByComparingTo("20000");
        assertThat(result.orElseThrow().matchedText()).isEqualTo("20 lucas");
    }

    @Test
    void conservaPrecisionExactaDeBigDecimalSinErrorBinario() {
        ParsedAmount tenCents = extractor.extract("0.10").orElseThrow();
        ParsedAmount twentyCents = extractor.extract("0,20").orElseThrow();

        assertThat(tenCents.value().add(twentyCents.value()))
                .isEqualByComparingTo(new BigDecimal("0.30"));
    }
}
