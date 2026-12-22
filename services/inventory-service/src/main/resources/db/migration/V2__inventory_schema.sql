CREATE TABLE stock_items (
    variant_id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    shop_id UUID NOT NULL,
    seller_keycloak_sub VARCHAR(128) NOT NULL,
    on_hand INT NOT NULL DEFAULT 0 CHECK (on_hand >= 0),
    -- Promised to checkouts that are not paid yet. Sellable stock is on_hand - reserved.
    reserved INT NOT NULL DEFAULT 0 CHECK (reserved >= 0),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_stock_items_never_oversold CHECK (reserved <= on_hand)
);

CREATE INDEX idx_stock_items_seller_product ON stock_items (seller_keycloak_sub, product_id);

CREATE TABLE reservations (
    checkout_id UUID PRIMARY KEY,
    status VARCHAR(16) NOT NULL CHECK (status IN ('RESERVED', 'REJECTED', 'COMMITTED', 'RELEASED')),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE reservation_items (
    checkout_id UUID NOT NULL REFERENCES reservations (checkout_id),
    variant_id UUID NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    PRIMARY KEY (checkout_id, variant_id)
);
