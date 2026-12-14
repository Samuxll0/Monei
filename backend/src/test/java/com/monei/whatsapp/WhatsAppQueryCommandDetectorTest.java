package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class WhatsAppQueryCommandDetectorTest {

    private final WhatsAppQueryCommandDetector detector = new WhatsAppQueryCommandDetector();

    @Test
    void reconoceVariantesDeConsultaMensualConYSinTildesMayusculasOSignos() {
        assertThat(detector.detect("¿Cuánto llevo este mes?"))
                .contains(new WhatsAppQueryCommandDetector.QueryCommand.MonthlySummary());
        assertThat(detector.detect("cuanto llevo este mes"))
                .contains(new WhatsAppQueryCommandDetector.QueryCommand.MonthlySummary());
        assertThat(detector.detect("RESUMEN!"))
                .contains(new WhatsAppQueryCommandDetector.QueryCommand.MonthlySummary());
        assertThat(detector.detect("mes"))
                .contains(new WhatsAppQueryCommandDetector.QueryCommand.MonthlySummary());
    }

    @Test
    void reconoceConsultasDeSaldoGeneralYPorCuentaIncluyendoNumeros() {
        assertThat(detector.detect("¿saldo?"))
                .contains(new WhatsAppQueryCommandDetector.QueryCommand.AllBalances());
        assertThat(detector.detect("Saldos"))
                .contains(new WhatsAppQueryCommandDetector.QueryCommand.AllBalances());

        Optional<WhatsAppQueryCommandDetector.QueryCommand> nequi = detector.detect("saldo nequi");
        assertThat(nequi).contains(new WhatsAppQueryCommandDetector.QueryCommand.AccountBalance("nequi"));

        Optional<WhatsAppQueryCommandDetector.QueryCommand> numbered = detector.detect("¿Saldo Cuenta 2?");
        assertThat(numbered).contains(new WhatsAppQueryCommandDetector.QueryCommand.AccountBalance("cuenta 2"));

        Optional<WhatsAppQueryCommandDetector.QueryCommand> withPrefixDe =
                detector.detect("Saldo de tarjeta 123");
        assertThat(withPrefixDe).contains(new WhatsAppQueryCommandDetector.QueryCommand.AccountBalance("tarjeta 123"));
    }

    @Test
    void noConfundeMovimientosConConsultas() {
        assertThat(detector.detect(null)).isEmpty();
        assertThat(detector.detect("   ")).isEmpty();
        assertThat(detector.detect("gasté 20000 en almuerzo")).isEmpty();
        assertThat(detector.detect("recibí 50000 de saldo")).isEmpty();
    }
}
