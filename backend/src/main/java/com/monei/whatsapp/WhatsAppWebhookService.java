package com.monei.whatsapp;

import com.monei.common.error.ApiException;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Orquesta verificación inicial del webhook, validación de firma HMAC, idempotencia por
 * {@code messageId} y despacho asíncrono de mensajes entrantes.
 */
@Service
public class WhatsAppWebhookService {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookService.class);
    private static final String SUBSCRIBE_MODE = "subscribe";

    private final WhatsAppSignatureVerifier signatureVerifier;
    private final WhatsAppWebhookParser parser;
    private final WhatsAppMessageRepository messageRepository;
    private final WhatsAppMessageDeduplicator deduplicator;
    private final WhatsAppAsyncDispatcher asyncDispatcher;

    public WhatsAppWebhookService(
            WhatsAppSignatureVerifier signatureVerifier,
            WhatsAppWebhookParser parser,
            WhatsAppMessageRepository messageRepository,
            WhatsAppMessageDeduplicator deduplicator,
            WhatsAppAsyncDispatcher asyncDispatcher) {
        this.signatureVerifier = signatureVerifier;
        this.parser = parser;
        this.messageRepository = messageRepository;
        this.deduplicator = deduplicator;
        this.asyncDispatcher = asyncDispatcher;
    }

    public Optional<String> verifyChallenge(String mode, String verifyToken, String challenge) {
        if (!SUBSCRIBE_MODE.equals(mode)
                || challenge == null
                || challenge.isBlank()
                || !signatureVerifier.isValidVerifyToken(verifyToken)) {
            log.warn("Intento inválido de verificación del webhook de WhatsApp.");
            return Optional.empty();
        }
        return Optional.of(challenge);
    }

    public void handleIncomingWebhook(byte[] rawBody, String signatureHeader) {
        if (!signatureVerifier.isValidSignature(rawBody, signatureHeader)) {
            log.warn("Petición al webhook de WhatsApp rechazada por firma ausente o inválida.");
            throw new ApiException(
                    HttpStatus.UNAUTHORIZED,
                    "INVALID_WEBHOOK_SIGNATURE",
                    "Firma del webhook inválida o ausente.");
        }

        List<IncomingMessage> messages = parser.parseTextMessages(rawBody);
        for (IncomingMessage message : messages) {
            if (claimIdempotency(message)) {
                asyncDispatcher.dispatch(message);
            } else {
                log.debug(
                        "Mensaje duplicado de WhatsApp ignorado por idempotencia: messageId={}, from={}",
                        message.messageId(),
                        PhoneNumberNormalizer.mask(message.from()));
            }
        }
    }

    private boolean claimIdempotency(IncomingMessage message) {
        if (messageRepository.existsByMessageId(message.messageId())) {
            return false;
        }
        try {
            deduplicator.insertMessageId(message.messageId(), message.receivedAt());
            return true;
        } catch (DataIntegrityViolationException ex) {
            return false;
        }
    }
}
