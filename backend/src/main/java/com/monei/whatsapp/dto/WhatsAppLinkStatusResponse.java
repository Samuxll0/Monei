package com.monei.whatsapp.dto;

import java.time.Instant;

/**
 * Estado actual de vinculación de WhatsApp del usuario autenticado (sin exponer el número completo).
 */
public record WhatsAppLinkStatusResponse(
        boolean linked,
        String status,
        String maskedPhone,
        Instant linkedAt,
        Instant pendingCodeExpiresAt,
        String botPhoneNumber) {
}
