-- Simulated money: what a customer can spend, and what a seller earned. One person can have both.
CREATE TABLE wallet_accounts (
    id UUID PRIMARY KEY,
    owner_keycloak_sub VARCHAR(128) NOT NULL,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('CUSTOMER', 'SELLER')),
    -- Always the sum of the entries. The check is the last guard against spending more than there is.
    balance NUMERIC(19, 2) NOT NULL CHECK (balance >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (owner_keycloak_sub, kind)
);

CREATE TABLE wallet_entries (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES wallet_accounts (id),
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('TOP_UP', 'PAYMENT', 'REFUND', 'SALE', 'WITHDRAWAL')),
    -- Positive for money that comes in, negative for money that goes out
    amount NUMERIC(19, 2) NOT NULL CHECK (amount <> 0),
    balance_after NUMERIC(19, 2) NOT NULL CHECK (balance_after >= 0),
    -- Already taken off the amount of a sale
    commission NUMERIC(19, 2),
    -- The transfer, checkout, subscription purchase or order that it is about
    reference_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    -- Nothing is booked twice, however often it is asked for
    UNIQUE (account_id, kind, reference_id)
);

CREATE INDEX idx_wallet_entries_account ON wallet_entries (account_id, id DESC);

-- A mistake is corrected with another entry, never by changing one
CREATE FUNCTION refuse_wallet_entry_change() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'wallet_entries is append-only';
END;
$$;

CREATE TRIGGER wallet_entries_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON wallet_entries
    FOR EACH STATEMENT EXECUTE FUNCTION refuse_wallet_entry_change();

-- Every request to move money in or out, also those that the simulated bank refused
CREATE TABLE wallet_transfers (
    id UUID PRIMARY KEY,
    account_id UUID NOT NULL REFERENCES wallet_accounts (id),
    idempotency_key VARCHAR(128) NOT NULL,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('TOP_UP', 'WITHDRAWAL')),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    outcome VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (account_id, idempotency_key)
);

ALTER TABLE payments ADD COLUMN from_wallet BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE refunds ADD COLUMN to_wallet BOOLEAN NOT NULL DEFAULT FALSE;
