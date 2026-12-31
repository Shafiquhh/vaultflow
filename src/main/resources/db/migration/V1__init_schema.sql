-- Digital Wallet & Fund Transfer System - Initial Schema
-- Safe to run on both fresh databases and existing Hibernate-initialized schemas.

CREATE TABLE IF NOT EXISTS wallet_users (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    email      VARCHAR(150) NOT NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

ALTER TABLE wallet_users
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE UNIQUE INDEX IF NOT EXISTS uk_wallet_users_email
    ON wallet_users (email);

CREATE TABLE IF NOT EXISTS wallets (
    id         BIGSERIAL PRIMARY KEY,
    balance    NUMERIC(19, 2) NOT NULL DEFAULT 0.00,
    user_id    BIGINT         NOT NULL,
    version    BIGINT         NOT NULL DEFAULT 0,
    updated_at TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_wallets_user FOREIGN KEY (user_id) REFERENCES wallet_users (id) ON DELETE RESTRICT,
    CONSTRAINT uk_wallets_user UNIQUE (user_id),
    CONSTRAINT chk_wallets_balance_non_negative CHECK (balance >= 0)
);

ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS version BIGINT NOT NULL DEFAULT 0;
ALTER TABLE wallets
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP;

CREATE INDEX IF NOT EXISTS idx_wallets_user_id
    ON wallets (user_id);

CREATE TABLE IF NOT EXISTS wallet_transactions (
    id                 BIGSERIAL PRIMARY KEY,
    amount             NUMERIC(19, 2) NOT NULL,
    type               VARCHAR(20)    NOT NULL,
    sender_wallet_id   BIGINT,
    receiver_wallet_id BIGINT         NOT NULL,
    description        VARCHAR(255),
    created_at         TIMESTAMP      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_wallet_tx_sender FOREIGN KEY (sender_wallet_id) REFERENCES wallets (id) ON DELETE RESTRICT,
    CONSTRAINT fk_wallet_tx_receiver FOREIGN KEY (receiver_wallet_id) REFERENCES wallets (id) ON DELETE RESTRICT,
    CONSTRAINT chk_wallet_tx_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_wallet_tx_type CHECK (type IN ('ADD_FUNDS', 'TRANSFER'))
);

ALTER TABLE wallet_transactions
    ADD COLUMN IF NOT EXISTS description VARCHAR(255);

CREATE INDEX IF NOT EXISTS idx_wallet_tx_sender_created
    ON wallet_transactions (sender_wallet_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_wallet_tx_receiver_created
    ON wallet_transactions (receiver_wallet_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_wallet_tx_created
    ON wallet_transactions (created_at DESC);

-- Add constraints safely if migrating from an older Hibernate-generated table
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
