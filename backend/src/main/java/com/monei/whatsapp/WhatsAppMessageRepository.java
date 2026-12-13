package com.monei.whatsapp;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio para consultar y registrar idempotencia de mensajes de WhatsApp por {@code messageId}.
 */
public interface WhatsAppMessageRepository extends JpaRepository<WhatsAppMessage, Long> {

    boolean existsByMessageId(String messageId);

    Optional<WhatsAppMessage> findByMessageId(String messageId);
}
