-- How many units of a limited sale were ordered. Locking the row of a sale makes its customers wait for each other.
CREATE TABLE sale_quotas (
    product_id UUID NOT NULL,
    sale_starts_at TIMESTAMPTZ NOT NULL,
    claimed INTEGER NOT NULL CHECK (claimed >= 0),
    revision BIGINT NOT NULL,
    PRIMARY KEY (product_id, sale_starts_at)
);

CREATE TABLE sale_claims (
    order_id UUID NOT NULL REFERENCES orders (id),
    product_id UUID NOT NULL,
    sale_starts_at TIMESTAMPTZ NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    -- Set when the order was cancelled
    released_at TIMESTAMPTZ,
    PRIMARY KEY (order_id, product_id),
    FOREIGN KEY (product_id, sale_starts_at) REFERENCES sale_quotas
);

CREATE INDEX idx_sale_claims_sale ON sale_claims (product_id, sale_starts_at) WHERE released_at IS NULL;
