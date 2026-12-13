package com.monei.whatsapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class WhatsAppSignatureVerifierTest {

    private static final String APP_SECRET = "mi-app-secret-de-prueba";
    private static final String VERIFY_TOKEN = "mi-verify-token-de-prueba";

    private WhatsAppSignatureVerifier createVerifier(String appSecret, String verifyToken) {
        WhatsAppProperties properties = new WhatsAppProperties();
        properties.setAppSecret(appSecret);
        properties.setVerifyToken(verifyToken);
        return new WhatsAppSignatureVerifier(properties);
    }

    @Test
    void aceptaFirmaHmacSha256ValidaSobreCuerpoCrudo() {
        WhatsAppSignatureVerifier verifier = createVerifier(APP_SECRET, VERIFY_TOKEN);
        byte[] rawBody = "{\"object\":\"whatsapp_business_account\"}".getBytes(StandardCharsets.UTF_8);
        String signature = WhatsAppSignatureVerifier.computeSignature(rawBody, APP_SECRET);

        assertThat(signature).startsWith("sha256=");
        assertThat(verifier.isValidSignature(rawBody, signature)).isTrue();
    }

    @Test
    void rechazaFirmaAusenteInvalidaOCuerpoAlterado() {
        WhatsAppSignatureVerifier verifier = createVerifier(APP_SECRET, VERIFY_TOKEN);
        byte[] rawBody = "{\"entry\":[]}".getBytes(StandardCharsets.UTF_8);
        String validSignature = WhatsAppSignatureVerifier.computeSignature(rawBody, APP_SECRET);

        assertThat(verifier.isValidSignature(rawBody, null)).isFalse();
        assertThat(verifier.isValidSignature(rawBody, "")).isFalse();
        assertThat(verifier.isValidSignature(rawBody, validSignature.replace("sha256=", ""))).isFalse();
        assertThat(verifier.isValidSignature(rawBody, "sha256=0000")).isFalse();

        byte[] alteredBody = "{\"entry\":[1]}".getBytes(StandardCharsets.UTF_8);
        assertThat(verifier.isValidSignature(alteredBody, validSignature)).isFalse();
    }

    @Test
    void rechazaSiFaltaSecretoConfigurado() {
        WhatsAppSignatureVerifier verifier = createVerifier("", VERIFY_TOKEN);
        byte[] rawBody = "{}".getBytes(StandardCharsets.UTF_8);
        String signature = WhatsAppSignatureVerifier.computeSignature(rawBody, APP_SECRET);

        assertThat(verifier.isValidSignature(rawBody, signature)).isFalse();
    }

    @Test
    void validaVerifyTokenEnTiempoConstante() {
        WhatsAppSignatureVerifier verifier = createVerifier(APP_SECRET, VERIFY_TOKEN);

        assertThat(verifier.isValidVerifyToken(VERIFY_TOKEN)).isTrue();
        assertThat(verifier.isValidVerifyToken("otro-token")).isFalse();
        assertThat(verifier.isValidVerifyToken(null)).isFalse();
        assertThat(verifier.isValidVerifyToken("")).isFalse();
        assertThat(createVerifier(APP_SECRET, "").isValidVerifyToken(VERIFY_TOKEN)).isFalse();
    }
}
