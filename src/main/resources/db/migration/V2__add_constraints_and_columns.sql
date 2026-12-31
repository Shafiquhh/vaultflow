-- Upgrade existing Hibernate-initialized schemas to the full production schema.
-- Safe and idempotent on both fresh databases (after V1) and baselined existing databases.

ALTER TABLE wallet_users
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE UNIQUE INDEX IF NOT EXISTS uk_wallet_users_email
    ON wallet_users (email);

ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;

ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_wallets_user_id
    ON wallets (user_id);

ALTER TABLE wallet_transactions
    ADD COLUMN IF NOT EXISTS description VARCHAR(255);

CREATE INDEX IF NOT EXISTS idx_wallet_tx_sender_created
    ON wallet_transactions (sender_wallet_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_wallet_tx_receiver_created
    ON wallet_transactions (receiver_wallet_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_wallet_tx_created
    ON wallet_transactions (created_at DESC);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_wallets_balance_non_negative'
    ) THEN
        ALTER TABLE wallets
            ADD CONSTRAINT chk_wallets_balance_non_negative CHECK (balance >= 0);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_wallet_tx_amount_positive'
    ) THEN
        ALTER TABLE wallet_transactions
            ADD CONSTRAINT chk_wallet_tx_amount_positive CHECK (amount > 0);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_wallet_tx_type'
    ) THEN
        ALTER TABLE wallet_transactions
            ADD CONSTRAINT chk_wallet_tx_type CHECK (type IN ('ADD_FUNDS', 'TRANSFER'));
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'uk_wallets_user'
    ) THEN
        ALTER TABLE wallets
            ADD CONSTRAINT uk_wallets_user UNIQUE (user_id);
    END IF;
END $$;
