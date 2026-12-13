package com.monei.whatsapp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Vínculo único de un usuario con su número de WhatsApp en formato E.164 y el hash del código temporal.
 */
@Entity
@Table(name = "whatsapp_links")
public class WhatsAppLink {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", columnDefinition = "BIGINT UNSIGNED")
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true, columnDefinition = "BIGINT UNSIGNED")
    private Long userId;

    @Column(name = "phone_e164", unique = true, length = 20)
    private String phoneE164;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 20)
    private WhatsAppLinkStatus status;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "code_hash", length = 64, columnDefinition = "CHAR(64)")
    private String codeHash;

    @Column(name = "code_expires_at")
    private Instant codeExpiresAt;

    @Column(name = "linked_at")
    private Instant linkedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WhatsAppLink() {
    }

    public WhatsAppLink(Long userId, String codeHash, Instant codeExpiresAt, Instant now) {
        this.userId = userId;
        this.status = WhatsAppLinkStatus.PENDING;
        this.codeHash = codeHash;
        this.codeExpiresAt = codeExpiresAt;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void assignPendingCode(String newCodeHash, Instant newExpiresAt, Instant now) {
        this.status = WhatsAppLinkStatus.PENDING;
        this.phoneE164 = null;
        this.linkedAt = null;
        this.codeHash = newCodeHash;
        this.codeExpiresAt = newExpiresAt;
        this.updatedAt = now;
    }

    public void clearCode(Instant now) {
        this.codeHash = null;
        this.codeExpiresAt = null;
        this.updatedAt = now;
    }

    public void markLinked(String normalizedPhoneE164, Instant now) {
        this.status = WhatsAppLinkStatus.LINKED;
        this.phoneE164 = normalizedPhoneE164;
        this.linkedAt = now;
        this.codeHash = null;
        this.codeExpiresAt = null;
        this.updatedAt = now;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = createdAt;
        }
    }

    @PreUpdate
    void onUpdate() {
        if (updatedAt == null) {
            updatedAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getPhoneE164() {
        return phoneE164;
    }

    public WhatsAppLinkStatus getStatus() {
        return status;
    }

    public String getCodeHash() {
        return codeHash;
    }

    public Instant getCodeExpiresAt() {
        return codeExpiresAt;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
