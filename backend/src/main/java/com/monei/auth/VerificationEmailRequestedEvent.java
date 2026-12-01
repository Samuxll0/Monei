package com.monei.auth;

/**
 * Evento interno disparado tras confirmar la transacción para enviar el enlace de verificación.
 */
public record VerificationEmailRequestedEvent(String recipientEmail, String recipientName, String verificationUrl) {
}
