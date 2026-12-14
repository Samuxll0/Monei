package com.monei.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Enruta mensajes entrantes de WhatsApp entre la verificación de códigos de 6 dígitos (HU-11.3)
 * y el registro de movimientos en lenguaje natural para números vinculados (HU-11.4).
 */
@Service
public class WhatsAppIncomingMessageRouter implements IncomingMessageProcessor {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppIncomingMessageRouter.class);

    private final WhatsAppLinkIncomingMessageProcessor linkProcessor;
    private final WhatsAppMessageHandler messageHandler;
    private final WhatsAppClient whatsAppClient;

    public WhatsAppIncomingMessageRouter(
            WhatsAppLinkIncomingMessageProcessor linkProcessor,
            WhatsAppMessageHandler messageHandler,
            WhatsAppClient whatsAppClient) {
        this.linkProcessor = linkProcessor;
        this.messageHandler = messageHandler;
        this.whatsAppClient = whatsAppClient;
    }

    @Override
    public void process(IncomingMessage message) {
        if (linkProcessor.isLinkingCodeMessage(message)) {
            linkProcessor.handleLinkingCode(message);
            return;
        }

        if (message == null || message.text() == null) {
            return;
        }

        final String normalizedPhone;
        try {
            normalizedPhone = PhoneNumberNormalizer.normalizeToE164(message.from());
        } catch (IllegalArgumentException ex) {
            log.warn("Mensaje entrante ignorado por número remitente inválido");
            return;
        }

        messageHandler.handleIncomingMessage(message).ifPresent(reply -> sendSafeReply(normalizedPhone, reply));
    }

    private void sendSafeReply(String toE164, String replyText) {
        try {
            WhatsAppSendResult result = whatsAppClient.sendText(toE164, replyText);
            if (result != null && !result.sent()) {
                log.error(
                        "Error al enviar confirmación de WhatsApp a phone={}: httpStatus={} providerErrorCode={}",
                        PhoneNumberNormalizer.mask(toE164),
                        result.httpStatus(),
                        result.providerErrorCode());
            }
        } catch (RuntimeException ex) {
            log.error(
                    "Error al enviar respuesta de movimiento por WhatsApp a phone={}: {}",
                    PhoneNumberNormalizer.mask(toE164),
                    ex.getClass().getSimpleName());
        }
    }
}
