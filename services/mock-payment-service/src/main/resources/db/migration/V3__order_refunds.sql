ALTER TABLE payments
    ALTER COLUMN status TYPE VARCHAR(20),
    ADD COLUMN refunded_amount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    DROP CONSTRAINT payments_status_check;

UPDATE payments SET refunded_amount = amount WHERE status = 'REFUNDED';

ALTER TABLE payments
    ADD CONSTRAINT payments_status_check CHECK (status IN (
        'PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELLED', 'PARTIALLY_REFUNDED', 'REFUNDED')),
    ADD CONSTRAINT ck_payments_never_over_refunded CHECK (refunded_amount BETWEEN 0 AND amount);

-- UNIQUE order_id: an order is refunded once, however often its cancellation is delivered
CREATE TABLE refunds (
    id UUID PRIMARY KEY,
    payment_id UUID NOT NULL REFERENCES payments (id),
    order_id UUID NOT NULL UNIQUE,
    amount NUMERIC(19, 2) NOT NULL CHECK (amount > 0),
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE refund_attempts (
    refund_id UUID NOT NULL REFERENCES refunds (id),
    idempotency_key VARCHAR(128) NOT NULL,
    outcome VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (refund_id, idempotency_key)
);
