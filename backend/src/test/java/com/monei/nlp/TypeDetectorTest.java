package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.transactions.TransactionType;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class TypeDetectorTest {

    private final TypeDetector detector = new TypeDetector();

    @ParameterizedTest(name = "gasto explícito: [{0}]")
    @ValueSource(strings = {
        "gasté 20000 en almuerzo",
        "gaste 20000 en almuerzo",
        "GASTÉ 20000 EN ALMUERZO",
        "pagué 15000 de internet",
        "pague 15000 de internet",
        "compré café 5000",
        "compre cafe 5000",
        "COMPRÉ PAN 4000",
        "me cobraron 30000 de cuota",
        "ME COBRARON 30000 DE CUOTA",
        "invertí en libros 80000",
        "inverti en libros 80000"
    })
    void detectaVerbosDeGastoConYSinTildeYMayusculas(String rawInput) {
        String normalized = TextNormalizer.normalize(rawInput);

        DetectedType result = detector.detect(normalized);

        assertThat(result).isEqualTo(new DetectedType(TransactionType.EXPENSE, false, false));
    }

    @ParameterizedTest(name = "ingreso explícito: [{0}]")
    @ValueSource(strings = {
        "recibí 50000 de bono",
        "recibi 50000 de bono",
        "RECIBÍ PAGO 100000",
        "me pagaron 200k",
        "ME PAGARON LA QUINCENA 2000000",
        "cobré 80000 por asesoría",
        "cobre 80000 por asesoria",
        "me consignaron 100k",
        "me llegó transferencia 300000",
        "me llego un bono 50000",
        "vendí la bici 500000",
        "vendi la bici 500000"
    })
    void detectaVerbosDeIngresoConYSinTildeYMayusculas(String rawInput) {
        String normalized = TextNormalizer.normalize(rawInput);

        DetectedType result = detector.detect(normalized);

        assertThat(result).isEqualTo(new DetectedType(TransactionType.INCOME, false, false));
    }

    @ParameterizedTest(name = "asumido como gasto: [{0}]")
    @ValueSource(strings = {
        "almuerzo 20000",
        "gastando 15000 en salidas",
        "pagando servicios 90000",
        "compramos mercado 120000",
        "recibimos bono 200000",
        "presté 50000 a juan",
        "preste 50000 a juan",
        "",
        "   "
    })
    void asumeGastoCuandoNoHayVerboClaroOEstaFueraDelDiccionario(String rawInput) {
        String normalized = TextNormalizer.normalize(rawInput);

        DetectedType result = detector.detect(normalized);

        assertThat(result).isEqualTo(new DetectedType(TransactionType.EXPENSE, true, false));
    }

    @Test
    void asumeGastoCuandoEntradaEsNula() {
        assertThat(detector.detect(null))
                .isEqualTo(new DetectedType(TransactionType.EXPENSE, true, false));
    }

    static Stream<Arguments> mixedTypeCases() {
        return Stream.of(
                Arguments.of("pagué 10000 y me pagaron 20000", TransactionType.EXPENSE),
                Arguments.of("me pagaron 20000 y pagué 10000", TransactionType.INCOME),
                Arguments.of("compré insumos y vendí producto", TransactionType.EXPENSE),
                Arguments.of("recibí bono y gasté en cena", TransactionType.INCOME));
    }

    @ParameterizedTest(name = "ambiguo ({1}): [{0}]")
    @MethodSource("mixedTypeCases")
    void cuandoHayVerbosDeAmbosTiposGanaElPrimeroYMarcaAmbiguo(
            String rawInput, TransactionType expectedWinner) {
        String normalized = TextNormalizer.normalize(rawInput);

        DetectedType result = detector.detect(normalized);

        assertThat(result).isEqualTo(new DetectedType(expectedWinner, false, true));
    }

    @ParameterizedTest(name = "fragmento ignorado: [{0}]")
    @ValueSource(strings = {
        "compresor de aire 80000",
        "desgaste de frenos 40000",
        "descobre factura 10000",
        "cobremos mañana 10000",
        "vendido ayer 30000",
        "recibido en porteria 15000",
        "prepague internet 20000",
        "paguemos la cuenta 20000"
    })
    void noConfundeFragmentosDentroDeOtrasPalabras(String rawInput) {
        String normalized = TextNormalizer.normalize(rawInput);

        DetectedType result = detector.detect(normalized);

        assertThat(result).isEqualTo(new DetectedType(TransactionType.EXPENSE, true, false));
    }

    @Test
    void noSeRompeAnteNegacionesFueraDeAlcance() {
        DetectedType result = detector.detect(TextNormalizer.normalize("no gasté nada"));

        assertThat(result).isNotNull();
    }

    @Test
    void permiteCargarDiccionarioEditableDesdeYamlExterno() {
        String customYaml = """
                types:
                  expense:
                    - aporte
                  income:
                    - gané
                """;
        TypeDetector customDetector = TypeDetector.fromYaml(
                new ByteArrayInputStream(customYaml.getBytes(StandardCharsets.UTF_8)));

        assertThat(customDetector.detect(TextNormalizer.normalize("aporte a fondo 30000")))
                .isEqualTo(new DetectedType(TransactionType.EXPENSE, false, false));
        assertThat(customDetector.detect(TextNormalizer.normalize("GANÉ premio 50000")))
                .isEqualTo(new DetectedType(TransactionType.INCOME, false, false));
    }
}
