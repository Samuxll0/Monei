package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import com.monei.accounts.AccountType;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class AccountDetectorTest {

    private final AccountDetector detector = new AccountDetector();

    private static List<AccountCandidate> singleCardUserAccounts() {
        return List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, true, false),
                new AccountCandidate(2L, "Nequi", AccountType.DIGITAL_WALLET, false, false),
                new AccountCandidate(3L, "Bancolombia", AccountType.BANK, false, false),
                new AccountCandidate(4L, "Tarjeta Nu", AccountType.CARD, false, false),
                new AccountCandidate(5L, "Billetera Café", AccountType.DIGITAL_WALLET, false, false));
    }

    static Stream<Arguments> matchedAccountCases() {
        return Stream.of(
                Arguments.of("gasté 20000 en almuerzo con nequi", "Nequi", false),
                Arguments.of("compré café 8000 en efectivo", "Efectivo", false),
                Arguments.of("pagué recibo 50000 desde bancolombia", "Bancolombia", false),
                Arguments.of("taxi 15000 con plata", "Efectivo", false),
                Arguments.of("cine 32000 con tarjeta", "Tarjeta Nu", false),
                Arguments.of("PAGUÉ MERCADO 90K CON BANCOL", "Bancolombia", false),
                Arguments.of("compré café 12000 CON BILLETERA CAFÉ", "Billetera Café", false),
                Arguments.of("gasté 20000 en almuerzo", "Efectivo", true),
                Arguments.of("cena con amigos 45000", "Efectivo", true),
                Arguments.of("", "Efectivo", true));
    }

    @ParameterizedTest(name = "[{0}] -> {1} (assumedDefault={2})")
    @MethodSource("matchedAccountCases")
    void detectaCuentaPorNombreSinonimosTildesPrefijoOSinMencion(
            String rawInput, String expectedAccountName, boolean expectedAssumedDefault) {
        DetectedAccount result = detector.detect(
                TextNormalizer.normalize(rawInput), singleCardUserAccounts());

        assertThat(result.isResolved()).isTrue();
        assertThat(result.status()).isEqualTo(AccountDetectionStatus.MATCHED);
        assertThat(result.account().name()).isEqualTo(expectedAccountName);
        assertThat(result.assumedDefault()).isEqualTo(expectedAssumedDefault);
        assertThat(result.ambiguous()).isFalse();
    }

    @Test
    void usaPredeterminadaCuandoEntradaEsNula() {
        DetectedAccount result = detector.detect(null, singleCardUserAccounts());

        assertThat(result.isResolved()).isTrue();
        assertThat(result.account().name()).isEqualTo("Efectivo");
        assertThat(result.assumedDefault()).isTrue();
    }

    @ParameterizedTest(name = "cuenta inexistente: [{0}]")
    @ValueSource(strings = {
        "gasté 20000 con daviplata",
        "pagué 50000 desde ahorros",
        "compré cena en cuenta falabella",
        "pagué 30000 con tarjeta"
    })
    void generaAvisoCuandoCuentaMencionadaNoExiste(String rawInput) {
        List<AccountCandidate> withoutCardOrDaviplata = List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, true, false),
                new AccountCandidate(2L, "Nequi", AccountType.DIGITAL_WALLET, false, false));

        DetectedAccount result = detector.detect(
                TextNormalizer.normalize(rawInput), withoutCardOrDaviplata);

        assertThat(result.isResolved()).isFalse();
        assertThat(result.status()).isEqualTo(AccountDetectionStatus.NOT_FOUND);
        assertThat(result.account()).isNull();
        assertThat(result.errorMessage()).isNotBlank();
    }

    @Test
    void marcaAmbiguaCuandoHayVariasCoincidenciasYNoHayPredeterminadaEntreEllas() {
        List<AccountCandidate> accounts = List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, true, false),
                new AccountCandidate(2L, "Visa", AccountType.CARD, false, false),
                new AccountCandidate(3L, "Master", AccountType.CARD, false, false));

        DetectedAccount result = detector.detect(
                TextNormalizer.normalize("compré vuelos por 300000 con tarjeta"),
                accounts);

        assertThat(result.isResolved()).isFalse();
        assertThat(result.status()).isEqualTo(AccountDetectionStatus.AMBIGUOUS);
        assertThat(result.ambiguous()).isTrue();
        assertThat(result.account()).isNull();
        assertThat(result.candidates())
                .extracting(AccountCandidate::name)
                .containsExactly("Visa", "Master");
        assertThat(result.errorMessage()).contains("Visa").contains("Master");
    }

    @Test
    void siPredeterminadaEstaEntreVariasCandidatasLaEligeYAvisa() {
        List<AccountCandidate> accounts = List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, false, false),
                new AccountCandidate(2L, "Visa", AccountType.CARD, true, false),
                new AccountCandidate(3L, "Master", AccountType.CARD, false, false));

        DetectedAccount result = detector.detect(
                TextNormalizer.normalize("pagué cena 80000 con tarjeta"),
                accounts);

        assertThat(result.isResolved()).isTrue();
        assertThat(result.status()).isEqualTo(AccountDetectionStatus.MATCHED);
        assertThat(result.account().name()).isEqualTo("Visa");
        assertThat(result.assumedDefault()).isTrue();
        assertThat(result.ambiguous()).isTrue();
        assertThat(result.candidates())
                .extracting(AccountCandidate::name)
                .containsExactly("Visa", "Master");
    }

    @Test
    void nuncaUsaCuentasArchivadasYRechazaSiSeMencionan() {
        List<AccountCandidate> accounts = List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, true, false),
                new AccountCandidate(2L, "Bancolombia", AccountType.BANK, false, true));

        DetectedAccount mentionedArchived = detector.detect(
                TextNormalizer.normalize("pagué 40000 con bancolombia"),
                accounts);
        assertThat(mentionedArchived.isResolved()).isFalse();
        assertThat(mentionedArchived.status()).isEqualTo(AccountDetectionStatus.NOT_FOUND);
        assertThat(mentionedArchived.errorMessage()).contains("archivada");

        DetectedAccount byTypeWhenOnlyArchivedExists = detector.detect(
                TextNormalizer.normalize("pagué 40000 con banco"),
                accounts);
        assertThat(byTypeWhenOnlyArchivedExists.isResolved()).isFalse();
        assertThat(byTypeWhenOnlyArchivedExists.status()).isEqualTo(AccountDetectionStatus.NOT_FOUND);
    }

    @Test
    void devuelveErrorControladoCuandoNoHayCuentasActivasNiPredeterminada() {
        List<AccountCandidate> onlyArchived = List.of(
                new AccountCandidate(1L, "Efectivo", AccountType.CASH, true, true));

        DetectedAccount result = detector.detect(
                TextNormalizer.normalize("gasté 20000 en almuerzo"),
                onlyArchived);

        assertThat(result.isResolved()).isFalse();
        assertThat(result.status()).isEqualTo(AccountDetectionStatus.NO_ACTIVE_ACCOUNTS);
        assertThat(result.errorMessage()).isNotBlank();
    }

    @Test
    void permiteCargarSinonimosEditablesDesdeYaml() {
        String customYaml = """
                accountTypeSynonyms:
                  plastico: CARD
                """;
        AccountDetector customDetector = AccountDetector.fromYaml(
                new ByteArrayInputStream(customYaml.getBytes(StandardCharsets.UTF_8)));

        DetectedAccount result = customDetector.detect(
                TextNormalizer.normalize("pagué 45000 con plastico"),
                singleCardUserAccounts());

        assertThat(result.isResolved()).isTrue();
        assertThat(result.account().name()).isEqualTo("Tarjeta Nu");
    }
}
