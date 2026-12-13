package com.monei.whatsapp;

import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inserta el identificador de mensaje en una transacción independiente para capturar colisiones de
 * unicidad sin contaminar la transacción invocadora.
 */
@Component
public class WhatsAppMessageDeduplicator {

    private final WhatsAppMessageRepository repository;

    public WhatsAppMessageDeduplicator(WhatsAppMessageRepository repository) {
        this.repository = repository;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void insertMessageId(String messageId, Instant receivedAt) {
        repository.saveAndFlush(new WhatsAppMessage(messageId, receivedAt));
    }
}
