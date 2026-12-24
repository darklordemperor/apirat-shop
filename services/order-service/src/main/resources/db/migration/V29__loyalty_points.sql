-- Points that customers earn when they receive an order, or get back with a cancelled or returned one
CREATE TABLE point_lots (
    id UUID PRIMARY KEY,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    order_id UUID NOT NULL REFERENCES orders (id),
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('EARNED', 'RETURNED')),
    points INT NOT NULL CHECK (points > 0),
    remaining INT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    UNIQUE (order_id, kind),
    CONSTRAINT ck_point_lots_never_overused CHECK (remaining BETWEEN 0 AND points)
);

CREATE INDEX idx_point_lots_customer ON point_lots (customer_keycloak_sub, expires_at);

-- One point is one baht. The platform bears it, like its own coupons.
ALTER TABLE checkouts
    ADD COLUMN points_discount NUMERIC(19, 2) NOT NULL DEFAULT 0 CHECK (points_discount >= 0),
    -- Of the points that were used, the time when the last of them would have expired
    ADD COLUMN points_expire_at TIMESTAMPTZ,
    DROP CONSTRAINT ck_checkouts_total,
    ADD CONSTRAINT ck_checkouts_total CHECK (
        grand_total = merchandise_total + shipping_total - product_discount - shipping_discount - points_discount);

ALTER TABLE orders
    ADD COLUMN points_discount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_orders_points CHECK (points_discount BETWEEN 0 AND subtotal - product_discount),
    DROP CONSTRAINT ck_orders_total,
    ADD CONSTRAINT ck_orders_total
        CHECK (total = subtotal + shipping_fee - product_discount - shipping_discount - points_discount);

ALTER TABLE order_returns
    ADD COLUMN points_back INT NOT NULL DEFAULT 0 CHECK (points_back >= 0);
