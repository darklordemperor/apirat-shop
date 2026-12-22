CREATE TABLE delivery_addresses (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    recipient_name VARCHAR(100) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    address VARCHAR(500) NOT NULL,
    is_default BOOLEAN NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_delivery_addresses_user ON delivery_addresses (user_id);
CREATE UNIQUE INDEX uq_delivery_addresses_default ON delivery_addresses (user_id) WHERE is_default;
