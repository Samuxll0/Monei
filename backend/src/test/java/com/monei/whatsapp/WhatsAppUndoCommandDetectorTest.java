package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class WhatsAppUndoCommandDetectorTest {

    private final WhatsAppUndoCommandDetector detector = new WhatsAppUndoCommandDetector();

    @Test
    void reconoceComandosDeDeshacerConYSinTildesMayusculasOPuntuacion() {
        assertThat(detector.isUndoCommand("borrar último")).isTrue();
        assertThat(detector.isUndoCommand("borrar ultimo")).isTrue();
        assertThat(detector.isUndoCommand("  BORRAR   ÚLTIMO! ")).isTrue();
        assertThat(detector.isUndoCommand("deshacer")).isTrue();
        assertThat(detector.isUndoCommand("Deshacer.")).isTrue();
        assertThat(detector.isUndoCommand("eliminar último")).isTrue();
        assertThat(detector.isUndoCommand("¡Eliminar ultimo!")).isTrue();
    }

    @Test
    void rechazaMensajesQueNoSonComandosExactos() {
        assertThat(detector.isUndoCommand(null)).isFalse();
        assertThat(detector.isUndoCommand("   ")).isFalse();
        assertThat(detector.isUndoCommand("gasté 20000 en almuerzo")).isFalse();
        assertThat(detector.isUndoCommand("quiero borrar último gasto 20000")).isFalse();
        assertThat(detector.isUndoCommand("deshacer saldo")).isFalse();
    }

    @Test
    void permitePersonalizarListaDeComandos() {
        WhatsAppUndoCommandDetector custom = new WhatsAppUndoCommandDetector(List.of("anular último"));
        assertThat(custom.isUndoCommand("Anular ultimo")).isTrue();
        assertThat(custom.isUndoCommand("deshacer")).isFalse();
    }
}
