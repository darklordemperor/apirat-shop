-- "Buy 2 get 10% off" (QUANTITY) and "cheaper together" (SET). A shop lowers its own prices with them.
CREATE TABLE bundles (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL,
    seller_keycloak_sub VARCHAR(128) NOT NULL,
    name VARCHAR(60) NOT NULL,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('QUANTITY', 'SET')),
    -- Empty for all products of the shop
    product_ids UUID[] NOT NULL,
    min_quantity INT CHECK (min_quantity BETWEEN 2 AND 99),
    percent INT NOT NULL CHECK (percent BETWEEN 1 AND 90),
    starts_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_bundles_kind CHECK (
        (kind = 'QUANTITY' AND min_quantity IS NOT NULL)
        OR (kind = 'SET' AND min_quantity IS NULL AND cardinality(product_ids) BETWEEN 2 AND 5))
);

CREATE INDEX idx_bundles_shop ON bundles (shop_id) WHERE active;
CREATE INDEX idx_bundles_seller ON bundles (seller_keycloak_sub);

-- What a bundle took off the whole line. The subtotal of the order is already without it.
ALTER TABLE order_items
    ADD COLUMN discount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD COLUMN bundle_id UUID REFERENCES bundles (id),
    ADD CONSTRAINT ck_order_items_discount CHECK (discount >= 0 AND discount < unit_price * quantity OR discount = 0);

CREATE INDEX idx_order_items_bundle ON order_items (bundle_id) WHERE bundle_id IS NOT NULL;
