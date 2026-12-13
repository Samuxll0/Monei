package com.monei.whatsapp;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Implementación por defecto de {@link IncomingMessageProcessor} previa a HU-11.4.
 * Nunca registra el texto del mensaje ni el número telefónico completo.
 */
public class LoggingIncomingMessageProcessor implements IncomingMessageProcessor {

    private static final Logger log = LoggerFactory.getLogger(LoggingIncomingMessageProcessor.class);

    @Override
    public void process(IncomingMessage message) {
        log.info(
                "Mensaje de WhatsApp recibido para procesamiento: messageId={}, from={}",
                message.messageId(),
                PhoneNumberNormalizer.mask(message.from()));
    }
}
