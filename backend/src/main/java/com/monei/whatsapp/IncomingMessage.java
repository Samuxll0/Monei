package com.monei.whatsapp;

import java.time.Instant;

/**
 * Modelo interno normalizado de un mensaje de texto entrante desde WhatsApp.
 */
public record IncomingMessage(
        String messageId,
        String from,
        String text,
        Instant receivedAt) {
}
