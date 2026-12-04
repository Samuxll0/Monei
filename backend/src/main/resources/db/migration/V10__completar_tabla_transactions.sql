ALTER TABLE transactions
    ADD COLUMN type VARCHAR(20) NOT NULL DEFAULT 'EXPENSE' AFTER category_id,
    ADD COLUMN to_account_id BIGINT UNSIGNED NULL AFTER type,
    ADD COLUMN note VARCHAR(255) NULL AFTER occurred_on,
    ADD COLUMN source VARCHAR(20) NOT NULL DEFAULT 'APP' AFTER note,
    ADD CONSTRAINT fk_transactions_to_account
        FOREIGN KEY (to_account_id) REFERENCES accounts(id),
    ADD CONSTRAINT chk_transactions_amount_positive
        CHECK (amount > 0);

CREATE INDEX idx_transactions_user_occurred_on
    ON transactions (user_id, occurred_on);

CREATE INDEX idx_transactions_user_account
    ON transactions (user_id, account_id);

CREATE INDEX idx_transactions_user_to_account
    ON transactions (user_id, to_account_id);
