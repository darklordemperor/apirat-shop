CREATE TABLE payments (
    id UUID PRIMARY KEY,
    checkout_id UUID NOT NULL UNIQUE,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    amount NUMERIC(19, 2) NOT NULL CHECK (amount >= 0),
    status VARCHAR(16) NOT NULL
        CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'REFUNDED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

-- One row per Idempotency-Key, so repeating a request never charges twice
CREATE TABLE payment_attempts (
    payment_id UUID NOT NULL REFERENCES payments (id),
    idempotency_key VARCHAR(128) NOT NULL,
    outcome VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (payment_id, idempotency_key)
);
