CREATE TABLE whatsapp_links (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    phone_e164 VARCHAR(20) NULL,
    status VARCHAR(20) NOT NULL,
    code_hash CHAR(64) NULL,
    code_expires_at DATETIME(6) NULL,
    linked_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_whatsapp_links PRIMARY KEY (id),
    CONSTRAINT uq_whatsapp_links_user UNIQUE (user_id),
    CONSTRAINT uq_whatsapp_links_phone UNIQUE (phone_e164),
    CONSTRAINT fk_whatsapp_links_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    INDEX idx_whatsapp_links_code_hash (code_hash)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
