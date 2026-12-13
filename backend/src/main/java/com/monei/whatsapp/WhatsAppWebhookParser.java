package com.monei.whatsapp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Extrae únicamente mensajes individuales de texto desde los eventos JSON del webhook de Meta,
 * normalizando teléfonos a E.164 e ignorando eventos no textuales, multimedia o de grupos.
 */
@Component
public class WhatsAppWebhookParser {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookParser.class);
    private static final int MAX_MESSAGE_ID_LENGTH = 128;

    private final ObjectMapper objectMapper;
    private final Clock clock;

    public WhatsAppWebhookParser(ObjectMapper objectMapper, Clock clock) {
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public List<IncomingMessage> parseTextMessages(byte[] rawBody) {
        if (rawBody == null || rawBody.length == 0) {
            return List.of();
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawBody);
        } catch (IOException ex) {
            log.warn("Webhook de WhatsApp recibido con JSON mal formado; se ignora sin procesar.");
            return List.of();
        }

        if (root == null || !root.isObject()) {
            log.warn("Webhook de WhatsApp recibido con estructura JSON inesperada; se ignora.");
            return List.of();
        }

        JsonNode entries = root.path("entry");
        if (!entries.isArray()) {
            return List.of();
        }

        List<IncomingMessage> result = new ArrayList<>();
        for (JsonNode entry : entries) {
            JsonNode changes = entry.path("changes");
            if (!changes.isArray()) {
                continue;
            }
            for (JsonNode change : changes) {
                JsonNode messages = change.path("value").path("messages");
                if (!messages.isArray()) {
                    continue;
                }
                for (JsonNode messageNode : messages) {
                    extractTextMessage(messageNode).ifPresent(result::add);
                }
            }
        }
        return result;
    }

    private java.util.Optional<IncomingMessage> extractTextMessage(JsonNode messageNode) {
        if (!"text".equals(textOrNull(messageNode.path("type")))) {
            return java.util.Optional.empty();
        }
        if (hasNonEmptyText(messageNode.path("group_id"))
                || hasNonEmptyText(messageNode.path("context").path("group_id"))) {
            return java.util.Optional.empty();
        }

        String messageId = textOrNull(messageNode.path("id"));
        String rawFrom = textOrNull(messageNode.path("from"));
        String textBody = textOrNull(messageNode.path("text").path("body"));

        if (messageId == null || messageId.isBlank() || messageId.length() > MAX_MESSAGE_ID_LENGTH) {
            return java.util.Optional.empty();
        }
        if (rawFrom == null || rawFrom.isBlank() || textBody == null || textBody.isBlank()) {
            return java.util.Optional.empty();
        }

        String normalizedFrom;
        try {
            normalizedFrom = normalizeSenderPhone(rawFrom);
        } catch (IllegalArgumentException ex) {
            log.warn(
                    "Mensaje de WhatsApp con remitente inválido ignorado: messageId={}, from={}",
                    messageId,
                    PhoneNumberNormalizer.mask(rawFrom));
            return java.util.Optional.empty();
        }

        Instant receivedAt = parseTimestamp(textOrNull(messageNode.path("timestamp")));
        return java.util.Optional.of(new IncomingMessage(messageId, normalizedFrom, textBody, receivedAt));
    }

    private String normalizeSenderPhone(String rawFrom) {
        try {
            return PhoneNumberNormalizer.normalizeToE164(rawFrom);
        } catch (IllegalArgumentException firstFailure) {
            String trimmed = rawFrom.trim();
            if (!trimmed.startsWith("+") && !trimmed.startsWith("00")) {
                return PhoneNumberNormalizer.normalizeToE164("+" + trimmed);
            }
            throw firstFailure;
        }
    }

    private Instant parseTimestamp(String rawTimestamp) {
        if (rawTimestamp == null || rawTimestamp.isBlank()) {
            return clock.instant();
        }
        try {
            long epochSeconds = Long.parseLong(rawTimestamp.trim());
            return Instant.ofEpochSecond(epochSeconds);
        } catch (RuntimeException ex) {
            return clock.instant();
        }
    }

    private static boolean hasNonEmptyText(JsonNode node) {
        return node.isTextual() && !node.asText().isBlank();
    }

    private static String textOrNull(JsonNode node) {
        return node.isTextual() ? node.asText() : null;
    }
}
