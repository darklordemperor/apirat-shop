-- Customers who want their membership to go on, paid from the wallet. Without a row it just ends.
CREATE TABLE subscription_renewals (
    user_id UUID PRIMARY KEY REFERENCES users (id),
    created_at TIMESTAMPTZ NOT NULL,
    -- What the customer was told: after which term, which plan, and what it costs. Nothing else may be charged.
    term_id UUID REFERENCES subscription_terms (id),
    tier VARCHAR(16),
    period VARCHAR(16),
    price NUMERIC(19, 2),
    next_attempt_at TIMESTAMPTZ,
    -- Since the customer was told
    failed BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK (num_nulls(term_id, tier, period, price, next_attempt_at) IN (0, 5))
);

ALTER TABLE subscription_purchases ADD COLUMN renewal BOOLEAN NOT NULL DEFAULT FALSE;
