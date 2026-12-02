ALTER TABLE transactions
    ADD COLUMN category_id BIGINT UNSIGNED NULL AFTER account_id,
    ADD CONSTRAINT fk_transactions_category FOREIGN KEY (category_id) REFERENCES categories (id),
    ADD INDEX idx_transactions_user_category (user_id, category_id);
