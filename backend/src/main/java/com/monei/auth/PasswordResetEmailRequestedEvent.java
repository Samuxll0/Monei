package com.monei.auth;

/**
 * Evento publicado dentro de la transacción de recuperación para enviar el enlace tras el commit.
 */
public record PasswordResetEmailRequestedEvent(
        String recipientEmail,
        String recipientName,
        String resetUrl) {
}
