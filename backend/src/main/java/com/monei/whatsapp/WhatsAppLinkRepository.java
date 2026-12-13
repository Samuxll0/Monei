package com.monei.whatsapp;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repositorio JPA para la tabla {@code whatsapp_links}.
 */
public interface WhatsAppLinkRepository extends JpaRepository<WhatsAppLink, Long> {

    Optional<WhatsAppLink> findByUserId(Long userId);

    Optional<WhatsAppLink> findByCodeHash(String codeHash);

    Optional<WhatsAppLink> findByPhoneE164AndStatus(String phoneE164, WhatsAppLinkStatus status);

    void deleteByUserId(Long userId);
}
