package com.monei.whatsapp;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Implementación falsa en memoria de {@link WhatsAppClient} para pruebas automáticas y desarrollo
 * local sin credenciales reales de Meta.
 */
public class FakeWhatsAppClient implements WhatsAppClient {

    public record SentMessage(String toE164, String text, String messageId, Instant sentAt) {}

    private final CopyOnWriteArrayList<SentMessage> sentMessages = new CopyOnWriteArrayList<>();
    private volatile String nextFailureSummary;

    @Override
    public WhatsAppSendResult sendText(String to, String text) {
        final String normalizedPhone;
        try {
            normalizedPhone = PhoneNumberNormalizer.normalizeToE164(to);
        } catch (IllegalArgumentException ex) {
            return WhatsAppSendResult.failure(null, false, null, null, ex.getMessage());
        }

        String forcedFailure = this.nextFailureSummary;
        if (forcedFailure != null) {
            this.nextFailureSummary = null;
            return WhatsAppSendResult.failure(normalizedPhone, true, 503, 2, forcedFailure);
        }

        if (text == null || text.isBlank()) {
            return WhatsAppSendResult.failure(
                    normalizedPhone, false, null, null, "El texto del mensaje no puede estar vacío.");
        }

        String messageId = "wamid.fake." + UUID.randomUUID();
        sentMessages.add(new SentMessage(normalizedPhone, text, messageId, Instant.now()));
        return WhatsAppSendResult.success(normalizedPhone, messageId);
    }

    public List<SentMessage> getSentMessages() {
        return List.copyOf(sentMessages);
    }

    public Optional<SentMessage> getLastMessage() {
        if (sentMessages.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(sentMessages.getLast());
    }

    public void failNextSend(String errorSummary) {
        this.nextFailureSummary = errorSummary == null || errorSummary.isBlank()
                ? "Fallo simulado de envío"
                : errorSummary;
    }

    public void clear() {
        this.nextFailureSummary = null;
        sentMessages.clear();
    }
}
