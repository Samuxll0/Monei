package com.monei.whatsapp.dto;

import java.time.Instant;

/**
 * Respuesta devuelta al generar un código temporal de vinculación de WhatsApp.
 */
public record WhatsAppLinkCodeResponse(
        String code,
        Instant expiresAt,
        int expiresInSeconds,
        String botPhoneNumber) {
}
