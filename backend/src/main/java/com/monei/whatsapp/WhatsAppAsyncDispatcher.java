package com.monei.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Despacha mensajes de WhatsApp normalizados en segundo plano para responder rápidamente a Meta.
 */
@Component
public class WhatsAppAsyncDispatcher {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppAsyncDispatcher.class);

    private final IncomingMessageProcessor processor;

    public WhatsAppAsyncDispatcher(IncomingMessageProcessor processor) {
        this.processor = processor;
    }

    @Async("whatsappExecutor")
    public void dispatch(IncomingMessage message) {
        try {
            processor.process(message);
        } catch (Exception ex) {
            log.error(
                    "Error procesando mensaje entrante de WhatsApp: messageId={}, from={}, error={}",
                    message.messageId(),
                    PhoneNumberNormalizer.mask(message.from()),
                    ex.getClass().getSimpleName());
        }
    }
}
