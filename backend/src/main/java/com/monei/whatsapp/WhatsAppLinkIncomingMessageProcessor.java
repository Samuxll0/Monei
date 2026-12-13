package com.monei.whatsapp;

import com.monei.common.ratelimit.RateLimiter;
import java.time.Duration;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Procesa mensajes entrantes de 6 dígitos enviados al webhook de WhatsApp para completar la
 * vinculación de cuenta con control de frecuencia por número E.164.
 */
@Service
public class WhatsAppLinkIncomingMessageProcessor implements IncomingMessageProcessor {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppLinkIncomingMessageProcessor.class);
    private static final Pattern SIX_DIGIT_CODE_PATTERN = Pattern.compile("^\\d{6}$");
    private static final String RATE_LIMIT_PREFIX = "whatsapp-link:";
    private static final int MAX_ATTEMPTS_PER_HOUR = 5;
    private static final Duration RATE_LIMIT_WINDOW = Duration.ofHours(1);

    private static final String REPLY_LINKED_SUCCESS = "Listo, tu número quedó vinculado";
    private static final String REPLY_INVALID_OR_EXPIRED =
            "El código no es válido o expiró. Genera un nuevo código en Monei.";
    private static final String REPLY_GENERIC_LINK_FAILURE =
            "No fue posible completar la vinculación con este código. Solicita uno nuevo en Monei.";
    private static final String REPLY_RATE_LIMITED =
            "Has realizado demasiados intentos de vinculación. Intenta nuevamente en una hora.";

    private final WhatsAppLinkService linkService;
    private final WhatsAppClient whatsAppClient;
    private final RateLimiter rateLimiter;

    public WhatsAppLinkIncomingMessageProcessor(
            WhatsAppLinkService linkService,
            WhatsAppClient whatsAppClient,
            RateLimiter rateLimiter) {
        this.linkService = linkService;
        this.whatsAppClient = whatsAppClient;
        this.rateLimiter = rateLimiter;
    }

    @Override
    public void process(IncomingMessage message) {
        if (message == null || message.text() == null) {
            return;
        }

        String candidateCode = message.text().trim();
        if (!SIX_DIGIT_CODE_PATTERN.matcher(candidateCode).matches()) {
            log.debug("Mensaje entrante de WhatsApp omitido por WhatsAppLinkIncomingMessageProcessor: no es código de 6 dígitos");
            return;
        }

        String normalizedPhone;
        try {
            normalizedPhone = PhoneNumberNormalizer.normalizeToE164(message.from());
        } catch (IllegalArgumentException ex) {
            log.warn("No se pudo normalizar el número remitente de WhatsApp en flujo de vinculación");
            return;
        }

        if (!rateLimiter.tryConsume(RATE_LIMIT_PREFIX + normalizedPhone, MAX_ATTEMPTS_PER_HOUR, RATE_LIMIT_WINDOW)) {
            log.warn(
                    "Límite de intentos de vinculación de WhatsApp excedido para phone={}",
                    PhoneNumberNormalizer.mask(normalizedPhone));
            sendSafeReply(normalizedPhone, REPLY_RATE_LIMITED);
            return;
        }

        WhatsAppLinkService.VerificationOutcome outcome;
        try {
            outcome = linkService.verifyAndLink(normalizedPhone, candidateCode);
        } catch (DataIntegrityViolationException ex) {
            log.warn(
                    "Conflicto de concurrencia al vincular número de WhatsApp phone={}",
                    PhoneNumberNormalizer.mask(normalizedPhone));
            sendSafeReply(normalizedPhone, REPLY_GENERIC_LINK_FAILURE);
            return;
        }

        String reply = switch (outcome) {
            case LINKED_SUCCESS -> REPLY_LINKED_SUCCESS;
            case INVALID_OR_EXPIRED -> REPLY_INVALID_OR_EXPIRED;
            case ALREADY_LINKED_ELSEWHERE, USER_NOT_ACTIVE -> REPLY_GENERIC_LINK_FAILURE;
        };
        sendSafeReply(normalizedPhone, reply);
    }

    private void sendSafeReply(String toE164, String replyText) {
        try {
            whatsAppClient.sendText(toE164, replyText);
        } catch (RuntimeException ex) {
            log.warn(
                    "Error al enviar respuesta de vinculación de WhatsApp a phone={}: {}",
                    PhoneNumberNormalizer.mask(toE164),
                    ex.getMessage());
        }
    }
}
