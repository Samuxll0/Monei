package com.monei.whatsapp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongConsumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Cliente HTTP oficial de WhatsApp Cloud API de Meta con reintentos seguros ante fallos
 * transitorios y registro enmascarado sin secretos ni contenido de mensajes.
 */
public class MetaWhatsAppClient implements WhatsAppClient {

    private static final Logger log = LoggerFactory.getLogger(MetaWhatsAppClient.class);

    private static final Set<Integer> PERMANENT_META_ERROR_CODES = Set.of(
            131030, // Destinatario fuera de lista permitida en modo desarrollo
            131047, // Ventana de atención de 24 horas cerrada
            190,    // Token OAuth vencido o inválido
            131026, // Número no registrado en WhatsApp
            100     // Parámetro o phoneNumberId inválido
    );

    private static final Set<Integer> RETRYABLE_META_ERROR_CODES = Set.of(
            130429, // Límite de tasa Cloud API
            80007,  // Límite de tasa WABA
            4       // Application request limit reached
    );

    private final HttpClient httpClient;
    private final ObjectMapper objectMapper;
    private final URI messagesEndpoint;
    private final String accessToken;
    private final Duration readTimeout;
    private final List<Long> retryDelaysMs;
    private final LongConsumer sleeper;

    public MetaWhatsAppClient(WhatsAppProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, MetaWhatsAppClient::sleepMillis);
    }

    MetaWhatsAppClient(
            WhatsAppProperties properties, ObjectMapper objectMapper, LongConsumer sleeper) {
        Objects.requireNonNull(properties, "properties no puede ser nulo");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper no puede ser nulo");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper no puede ser nulo");

        String token = requireNonBlank(properties.getAccessToken(), "WHATSAPP_ACCESS_TOKEN");
        String phoneId = requireNonBlank(properties.getPhoneNumberId(), "WHATSAPP_PHONE_NUMBER_ID");
        String baseUrl = trimTrailingSlashes(
                requireNonBlank(properties.getBaseUrl(), "monei.whatsapp.base-url"));
        String apiVersion = trimSurroundingSlashes(
                requireNonBlank(properties.getApiVersion(), "WHATSAPP_API_VERSION"));

        this.accessToken = token;
        this.messagesEndpoint = URI.create(baseUrl + "/" + apiVersion + "/" + phoneId + "/messages");
        this.readTimeout = Duration.ofMillis(Math.max(500, properties.getReadTimeoutMs()));
        this.retryDelaysMs = properties.getRetryDelaysMs() == null
                ? List.of()
                : List.copyOf(properties.getRetryDelaysMs());
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(500, properties.getConnectTimeoutMs())))
                .build();
    }

    @Override
    public WhatsAppSendResult sendText(String to, String text) {
        final String normalizedRecipient;
        try {
            normalizedRecipient = PhoneNumberNormalizer.normalizeToE164(to);
        } catch (IllegalArgumentException ex) {
            log.warn("No se envió mensaje WhatsApp: número destino inválido.");
            return WhatsAppSendResult.failure(null, false, null, null, ex.getMessage());
        }

        if (text == null || text.isBlank()) {
            log.warn(
                    "No se envió mensaje WhatsApp a {}: el texto está vacío.",
                    PhoneNumberNormalizer.mask(normalizedRecipient));
            return WhatsAppSendResult.failure(
                    normalizedRecipient, false, null, null, "El texto del mensaje no puede estar vacío.");
        }

        final String requestBody;
        try {
            requestBody = buildPayloadJson(normalizedRecipient, text);
        } catch (JsonProcessingException ex) {
            log.error(
                    "No se pudo serializar el payload para WhatsApp a {}.",
                    PhoneNumberNormalizer.mask(normalizedRecipient));
            return WhatsAppSendResult.failure(
                    normalizedRecipient, false, null, null, "Error serializando el mensaje.");
        }

        String maskedPhone = PhoneNumberNormalizer.mask(normalizedRecipient);
        int maxAttempts = 1 + retryDelaysMs.size();
        WhatsAppSendResult lastFailure = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            HttpRequest request = HttpRequest.newBuilder(messagesEndpoint)
                    .timeout(readTimeout)
                    .header("Authorization", "Bearer " + accessToken)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                    .build();
            try {
                HttpResponse<String> response =
                        httpClient.send(request, HttpResponse.BodyHandlers.ofString());
                int status = response.statusCode();

                if (status >= 200 && status < 300) {
                    String providerMessageId = extractMessageId(response.body());
                    return WhatsAppSendResult.success(normalizedRecipient, providerMessageId);
                }

                ProviderErrorInfo errorInfo = extractErrorInfo(response.body());
                boolean retryable = isRetryable(status, errorInfo.code());
                lastFailure = WhatsAppSendResult.failure(
                        normalizedRecipient,
                        retryable,
                        status,
                        errorInfo.code(),
                        buildSafeSummary(status, errorInfo.code()));

                if (!retryable) {
                    log.error(
                            "Error permanente enviando WhatsApp a {}: status={}, providerCode={}",
                            maskedPhone,
                            status,
                            errorInfo.code());
                    return lastFailure;
                }

                log.warn(
                        "Fallo transitorio enviando WhatsApp a {} (intento {}/{}): status={}, providerCode={}",
                        maskedPhone,
                        attempt,
                        maxAttempts,
                        status,
                        errorInfo.code());
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                log.warn("Envío WhatsApp a {} interrumpido.", maskedPhone);
                return WhatsAppSendResult.failure(
                        normalizedRecipient, false, null, null, "Envío interrumpido.");
            } catch (IOException ex) {
                lastFailure = WhatsAppSendResult.failure(
                        normalizedRecipient,
                        true,
                        null,
                        null,
                        "Error de red comunicando con WhatsApp Cloud API.");
                log.warn(
                        "Error de red enviando WhatsApp a {} (intento {}/{}): {}",
                        maskedPhone,
                        attempt,
                        maxAttempts,
                        ex.getClass().getSimpleName());
            }

            if (attempt < maxAttempts) {
                sleeper.accept(retryDelaysMs.get(attempt - 1));
            }
        }

        log.error(
                "Agotados {} intentos enviando WhatsApp a {}: status={}, providerCode={}",
                maxAttempts,
                maskedPhone,
                lastFailure != null ? lastFailure.httpStatus() : null,
                lastFailure != null ? lastFailure.providerErrorCode() : null);
        return lastFailure != null
                ? lastFailure
                : WhatsAppSendResult.failure(
                        normalizedRecipient, true, null, null, "Error desconocido enviando mensaje.");
    }

    private String buildPayloadJson(String recipientE164, String text) throws JsonProcessingException {
        Map<String, Object> payload = Map.of(
                "messaging_product", "whatsapp",
                "recipient_type", "individual",
                "to", recipientE164,
                "type", "text",
                "text", Map.of(
                        "preview_url", false,
                        "body", text));
        return objectMapper.writeValueAsString(payload);
    }

    private String extractMessageId(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode idNode = root.path("messages").path(0).path("id");
            return idNode.isTextual() ? idNode.asText() : null;
        } catch (JsonProcessingException ex) {
            return null;
        }
    }

    private ProviderErrorInfo extractErrorInfo(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return new ProviderErrorInfo(null);
        }
        try {
            JsonNode errorNode = objectMapper.readTree(responseBody).path("error");
            Integer code = errorNode.path("code").isInt() ? errorNode.path("code").asInt() : null;
            return new ProviderErrorInfo(code);
        } catch (JsonProcessingException ex) {
            return new ProviderErrorInfo(null);
        }
    }

    private static boolean isRetryable(int httpStatus, Integer providerErrorCode) {
        if (providerErrorCode != null && PERMANENT_META_ERROR_CODES.contains(providerErrorCode)) {
            return false;
        }
        if (httpStatus == 429 || httpStatus >= 500) {
            return true;
        }
        if (providerErrorCode != null && RETRYABLE_META_ERROR_CODES.contains(providerErrorCode)) {
            return true;
        }
        return false;
    }

    private static String buildSafeSummary(int httpStatus, Integer providerErrorCode) {
        return providerErrorCode != null
                ? "Error de WhatsApp Cloud API (HTTP " + httpStatus + ", código " + providerErrorCode + ")."
                : "Error de WhatsApp Cloud API (HTTP " + httpStatus + ").";
    }

    private static String requireNonBlank(String value, String variableName) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(
                    "Falta configurar la propiedad o variable obligatoria: " + variableName);
        }
        return value.trim();
    }

    private static String trimTrailingSlashes(String value) {
        int end = value.length();
        while (end > 0 && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(0, end);
    }

    private static String trimSurroundingSlashes(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && value.charAt(start) == '/') {
            start++;
        }
        while (end > start && value.charAt(end - 1) == '/') {
            end--;
        }
        return value.substring(start, end);
    }

    private static void sleepMillis(long delayMs) {
        if (delayMs <= 0) {
            return;
        }
        try {
            Thread.sleep(delayMs);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private record ProviderErrorInfo(Integer code) {}
}
