ALTER TABLE accounts
    ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'CASH' AFTER name,
    ADD COLUMN archived BOOLEAN NOT NULL DEFAULT FALSE AFTER initial_balance,
    ADD COLUMN is_default BOOLEAN NOT NULL DEFAULT FALSE AFTER archived,
    ADD CONSTRAINT chk_accounts_type CHECK (type IN ('CASH', 'BANK', 'DIGITAL_WALLET', 'CARD')),
    ADD INDEX idx_accounts_user_archived (user_id, archived);
