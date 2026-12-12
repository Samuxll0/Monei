package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class FakeWhatsAppClientTest {

    @Test
    void guardaMensajesEnMemoriaNormalizadosAE164() {
        FakeWhatsAppClient fakeClient = new FakeWhatsAppClient();

        WhatsAppSendResult result = fakeClient.sendText("300 123-4567", "Hola desde Monei");

        assertThat(result.sent()).isTrue();
        assertThat(result.recipientE164()).isEqualTo("+573001234567");
        assertThat(result.providerMessageId()).startsWith("wamid.fake.");
        assertThat(fakeClient.getSentMessages()).hasSize(1);
        assertThat(fakeClient.getLastMessage()).isPresent();
        assertThat(fakeClient.getLastMessage().orElseThrow().toE164()).isEqualTo("+573001234567");
        assertThat(fakeClient.getLastMessage().orElseThrow().text()).isEqualTo("Hola desde Monei");

        fakeClient.clear();
        assertThat(fakeClient.getSentMessages()).isEmpty();
    }

    @Test
    void devuelveFalloControladoSiElTelefonoEsInvalido() {
        FakeWhatsAppClient fakeClient = new FakeWhatsAppClient();

        WhatsAppSendResult result = fakeClient.sendText("telefono-malo", "Prueba");

        assertThat(result.sent()).isFalse();
        assertThat(result.retryableError()).isFalse();
        assertThat(fakeClient.getSentMessages()).isEmpty();
    }
}
