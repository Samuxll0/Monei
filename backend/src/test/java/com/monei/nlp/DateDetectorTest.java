package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class DateDetectorTest {

    // Miércoles 15 de abril de 2026 10:00 America/Bogota
    private static final Clock FIXED_CLOCK =
            Clock.fixed(Instant.parse("2026-04-15T15:00:00Z"), DateDetector.APP_ZONE);

    // Viernes 2 de enero de 2026 10:00 America/Bogota
    private static final Clock NEW_YEAR_CLOCK =
            Clock.fixed(Instant.parse("2026-01-02T15:00:00Z"), DateDetector.APP_ZONE);

    // 2026-04-16T02:30:00Z corresponde al 15 de abril 21:30 en America/Bogota
    private static final Clock UTC_NEXT_DAY_BOGOTA_SAME_DAY_CLOCK =
            Clock.fixed(Instant.parse("2026-04-16T02:30:00Z"), ZoneOffset.UTC);

    // Jueves 5 de marzo de 2026 (febrero anterior tiene 28 días)
    private static final Clock MARCH_CLOCK =
            Clock.fixed(Instant.parse("2026-03-05T15:00:00Z"), DateDetector.APP_ZONE);

    private final DateDetector detector = new DateDetector(FIXED_CLOCK);

    static Stream<Arguments> validDateCases() {
        return Stream.of(
                Arguments.of("hoy gasté 20000 en almuerzo", LocalDate.of(2026, 4, 15), false),
                Arguments.of("ayer taxi 15k", LocalDate.of(2026, 4, 14), false),
                Arguments.of("anteayer compré café 8000", LocalDate.of(2026, 4, 13), false),
                Arguments.of("antier pagué internet 90k", LocalDate.of(2026, 4, 13), false),
                Arguments.of("el lunes compré mercado 120k", LocalDate.of(2026, 4, 13), false),
                Arguments.of("el miércoles salida 30000", LocalDate.of(2026, 4, 8), false),
                Arguments.of("el domingo almuerzo 45000", LocalDate.of(2026, 4, 12), false),
                Arguments.of("3 de abril pagué luz 70k", LocalDate.of(2026, 4, 3), false),
                Arguments.of("3 de diciembre cena 60k", LocalDate.of(2025, 12, 3), false),
                Arguments.of("3/12 regalo 80000", LocalDate.of(2025, 12, 3), false),
                Arguments.of("10/04 bus 3200", LocalDate.of(2026, 4, 10), false),
                Arguments.of("03-12-2025 arriendo 1.200.000", LocalDate.of(2025, 12, 3), false),
                Arguments.of("2026-04-01 peaje 14500", LocalDate.of(2026, 4, 1), false),
                Arguments.of("el 3 pagué agua 55000", LocalDate.of(2026, 4, 3), false),
                Arguments.of("el 28 compré droga 25000", LocalDate.of(2026, 3, 28), false));
    }

    @ParameterizedTest(name = "{0} -> {1} (assumedToday={2})")
    @MethodSource("validDateCases")
    void detectaExpresionesDeFechaValidasConRelojFijo(
            String rawInput, LocalDate expectedDate, boolean expectedAssumedToday) {
        DetectedDate result = detector.detect(TextNormalizer.normalize(rawInput));

        assertThat(result.isValid()).isTrue();
        assertThat(result.status()).isEqualTo(DateDetectionStatus.VALID);
        assertThat(result.date()).isEqualTo(expectedDate);
        assertThat(result.assumedToday()).isEqualTo(expectedAssumedToday);
        assertThat(result.errorMessage()).isNull();
    }

    @ParameterizedTest(name = "sin fecha -> hoy: [{0}]")
    @ValueSource(strings = {
        "gasté 20000 en almuerzo",
        "en la mañana compré café 8000",
        "esta mañana pagué taxi 15k",
        "",
        "   "
    })
    void cuandoNoHayFechaUsaHoyEnBogotaYMarcaAssumedToday(String rawInput) {
        DetectedDate result = detector.detect(TextNormalizer.normalize(rawInput));

        assertThat(result.isValid()).isTrue();
        assertThat(result.date()).isEqualTo(LocalDate.of(2026, 4, 15));
        assertThat(result.assumedToday()).isTrue();
    }

    @Test
    void usaHoyCuandoEntradaEsNula() {
        DetectedDate result = detector.detect(null);

        assertThat(result.isValid()).isTrue();
        assertThat(result.date()).isEqualTo(LocalDate.of(2026, 4, 15));
        assertThat(result.assumedToday()).isTrue();
    }

    @Test
    void interpretaCambioDeAnioEnFechasSinAnio() {
        DateDetector jan2Detector = new DateDetector(NEW_YEAR_CLOCK);

        assertThat(jan2Detector.detect(TextNormalizer.normalize("30 de diciembre cena 80k")).date())
                .isEqualTo(LocalDate.of(2025, 12, 30));
        assertThat(jan2Detector.detect(TextNormalizer.normalize("30/12 cena 80k")).date())
                .isEqualTo(LocalDate.of(2025, 12, 30));
        assertThat(jan2Detector.detect(TextNormalizer.normalize("el 30 cena 80k")).date())
                .isEqualTo(LocalDate.of(2025, 12, 30));
    }

    @Test
    void respetaZonaHorariaAmericaBogotaFrenteAUct() {
        DateDetector bogotaDetector = new DateDetector(UTC_NEXT_DAY_BOGOTA_SAME_DAY_CLOCK);

        DetectedDate implicitToday = bogotaDetector.detect("almuerzo 20000");
        DetectedDate explicitToday = bogotaDetector.detect("hoy almuerzo 20000");

        assertThat(implicitToday.date()).isEqualTo(LocalDate.of(2026, 4, 15));
        assertThat(implicitToday.assumedToday()).isTrue();
        assertThat(explicitToday.date()).isEqualTo(LocalDate.of(2026, 4, 15));
        assertThat(explicitToday.assumedToday()).isFalse();
    }

    @ParameterizedTest(name = "fecha futura rechazada: [{0}]")
    @ValueSource(strings = {
        "03-12-2026 almuerzo 20000",
        "2026-04-16 taxi 15k",
        "20/04/2026 cena 50k",
        "mañana pago luz 70000",
        "pasado mañana cine 32000"
    })
    void rechazaFechasFuturasConAviso(String rawInput) {
        DetectedDate result = detector.detect(TextNormalizer.normalize(rawInput));

        assertThat(result.isValid()).isFalse();
        assertThat(result.status()).isEqualTo(DateDetectionStatus.FUTURE_DATE);
        assertThat(result.date()).isNull();
        assertThat(result.errorMessage()).isNotBlank();
    }

    @ParameterizedTest(name = "fecha inválida rechazada: [{0}]")
    @ValueSource(strings = {
        "31 de febrero almuerzo 20000",
        "29 de febrero de 2025 taxi 15000",
        "31/04 cena 40000",
        "32/01 mercado 100k",
        "15/13 pan 5000"
    })
    void rechazaFechasInexistentesConAviso(String rawInput) {
        DetectedDate result = detector.detect(TextNormalizer.normalize(rawInput));

        assertThat(result.isValid()).isFalse();
        assertThat(result.status()).isEqualTo(DateDetectionStatus.INVALID_DATE);
        assertThat(result.date()).isNull();
        assertThat(result.errorMessage()).isNotBlank();
    }

    @Test
    void rechazaDiaDeMesInexistenteEnMesAnterior() {
        DateDetector marchDetector = new DateDetector(MARCH_CLOCK);

        DetectedDate result = marchDetector.detect(TextNormalizer.normalize("el 31 mercado 90k"));

        assertThat(result.isValid()).isFalse();
        assertThat(result.status()).isEqualTo(DateDetectionStatus.INVALID_DATE);
        assertThat(result.errorMessage()).isNotBlank();
    }

    static Stream<Arguments> coordinatedDateAndAmountCases() {
        return Stream.of(
                Arguments.of(
                        "el 3 de diciembre gasté 20.000 en almuerzo",
                        LocalDate.of(2025, 12, 3),
                        new BigDecimal("20000")),
                Arguments.of(
                        "3/12 almuerzo 15k",
                        LocalDate.of(2025, 12, 3),
                        new BigDecimal("15000")),
                Arguments.of(
                        "el 3 compré café por 8000",
                        LocalDate.of(2026, 4, 3),
                        new BigDecimal("8000")),
                Arguments.of(
                        "03-12-2025 taxi 18.500",
                        LocalDate.of(2025, 12, 3),
                        new BigDecimal("18500")));
    }

    @ParameterizedTest(name = "coordinación fecha+monto: [{0}]")
    @MethodSource("coordinatedDateAndAmountCases")
    void fechaDetectadaNoAlteraMontoExtraido(
            String rawInput, LocalDate expectedDate, BigDecimal expectedAmount) {
        String normalized = TextNormalizer.normalize(rawInput);
        AmountExtractor amountExtractor = new AmountExtractor();

        DetectedDate detectedDate = detector.detect(normalized);
        Optional<ParsedAmount> extractedAmount = amountExtractor.extract(normalized);

        assertThat(detectedDate.isValid()).isTrue();
        assertThat(detectedDate.date()).isEqualTo(expectedDate);
        assertThat(extractedAmount).isPresent();
        assertThat(extractedAmount.orElseThrow().value()).isEqualByComparingTo(expectedAmount);
    }
}
