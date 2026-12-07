CREATE TABLE user_settings (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    main_currency CHAR(3) NOT NULL DEFAULT 'COP',
    date_format VARCHAR(16) NOT NULL DEFAULT 'DD/MM/YYYY',
    month_start_day TINYINT NOT NULL DEFAULT 1,
    theme VARCHAR(16) NOT NULL DEFAULT 'SYSTEM',
    onboarding_completed BOOLEAN NOT NULL DEFAULT FALSE,
    created_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_user_settings PRIMARY KEY (id),
    CONSTRAINT uk_user_settings_user UNIQUE (user_id),
    CONSTRAINT fk_user_settings_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT chk_user_settings_main_currency CHECK (main_currency IN ('COP', 'USD', 'EUR')),
    CONSTRAINT chk_user_settings_date_format CHECK (date_format IN ('DD/MM/YYYY', 'MM/DD/YYYY', 'YYYY-MM-DD')),
    CONSTRAINT chk_user_settings_month_start_day CHECK (month_start_day >= 1 AND month_start_day <= 28),
    CONSTRAINT chk_user_settings_theme CHECK (theme IN ('LIGHT', 'DARK', 'SYSTEM'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

INSERT INTO user_settings (user_id)
SELECT u.id
FROM users u
WHERE u.status = 'ACTIVE'
  AND NOT EXISTS (
      SELECT 1
      FROM user_settings us
      WHERE us.user_id = u.id
  );
