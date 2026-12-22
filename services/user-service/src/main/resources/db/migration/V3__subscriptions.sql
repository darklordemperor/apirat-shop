-- Paid membership time. Terms of one user follow each other and never overlap
CREATE TABLE subscription_terms (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    tier VARCHAR(16) NOT NULL CHECK (tier IN ('BRONZE', 'SILVER', 'GOLD')),
    period VARCHAR(16) NOT NULL CHECK (period IN ('MONTHLY', 'ANNUAL')),
    -- List price of the whole term, the base for the price of an upgrade
    full_price NUMERIC(19, 2) NOT NULL CHECK (full_price >= 0),
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CHECK (ends_at > starts_at),
    UNIQUE (user_id, starts_at)
);

CREATE INDEX idx_subscription_terms_user_end ON subscription_terms (user_id, ends_at);

CREATE TABLE subscription_purchases (
    -- Also the id under which mock-payment-service collects the money
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('START', 'UPGRADE', 'NEXT_TERM')),
    tier VARCHAR(16) NOT NULL CHECK (tier IN ('BRONZE', 'SILVER', 'GOLD')),
    period VARCHAR(16) NOT NULL CHECK (period IN ('MONTHLY', 'ANNUAL')),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount >= 0),
    full_price NUMERIC(19, 2) NOT NULL CHECK (full_price >= 0),
    upgraded_term_id UUID REFERENCES subscription_terms (id),
    status VARCHAR(20) NOT NULL CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'FAILED', 'CANCELLED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CHECK ((kind = 'UPGRADE') = (upgraded_term_id IS NOT NULL))
);

CREATE UNIQUE INDEX uq_subscription_purchases_open ON subscription_purchases (user_id)
    WHERE status = 'PENDING_PAYMENT';
