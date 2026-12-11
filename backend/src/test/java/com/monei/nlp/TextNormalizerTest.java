package com.monei.nlp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextNormalizerTest {

    @Test
    void normalizaMayusculasTildesYEspaciosMultiples() {
        assertThat(TextNormalizer.normalize("  Gasté   $20.000   en   Café\tMañana \n 1,5   MILLÓN "))
                .isEqualTo("gaste $20.000 en cafe manana 1,5 millon");
    }

    @Test
    void devuelveCadenaVaciaParaNuloOEnBlanco() {
        assertThat(TextNormalizer.normalize(null)).isEmpty();
        assertThat(TextNormalizer.normalize("")).isEmpty();
        assertThat(TextNormalizer.normalize("   \t\n  ")).isEmpty();
    }
}
