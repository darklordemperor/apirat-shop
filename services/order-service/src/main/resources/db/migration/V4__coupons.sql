CREATE TABLE coupons (
    id UUID PRIMARY KEY,
    code VARCHAR(20) NOT NULL UNIQUE,
    issuer VARCHAR(16) NOT NULL CHECK (issuer IN ('PLATFORM', 'SHOP')),
    scope VARCHAR(16) NOT NULL CHECK (scope IN ('ALL', 'SHOP', 'MALL')),
    shop_id UUID,
    seller_keycloak_sub VARCHAR(128),
    type VARCHAR(16) NOT NULL CHECK (type IN ('PRODUCT', 'SHIPPING')),
    discount_kind VARCHAR(16) NOT NULL CHECK (discount_kind IN ('FIXED', 'PERCENT')),
    discount_value NUMERIC(19, 2) NOT NULL CHECK (discount_value > 0),
    min_spend NUMERIC(19, 2) NOT NULL CHECK (min_spend >= 0),
    max_discount NUMERIC(19, 2) CHECK (max_discount > 0),
    min_tier VARCHAR(16) CHECK (min_tier IN ('BRONZE', 'SILVER', 'GOLD')),
    expires_at TIMESTAMPTZ NOT NULL,
    usage_limit INT NOT NULL CHECK (usage_limit > 0),
    used_count INT NOT NULL DEFAULT 0,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_coupons_never_overused CHECK (used_count BETWEEN 0 AND usage_limit),
    CONSTRAINT ck_coupons_percent CHECK (discount_kind <> 'PERCENT' OR discount_value <= 100),
    CONSTRAINT ck_coupons_owner CHECK (
        (issuer = 'SHOP' AND scope = 'SHOP' AND shop_id IS NOT NULL AND seller_keycloak_sub IS NOT NULL
            AND min_tier IS NULL)
        OR (issuer = 'PLATFORM' AND scope <> 'SHOP' AND shop_id IS NULL AND seller_keycloak_sub IS NULL))
);

CREATE INDEX idx_coupons_shop ON coupons (shop_id) WHERE shop_id IS NOT NULL;

ALTER TABLE checkouts
    ADD COLUMN product_discount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD COLUMN shipping_discount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    DROP CONSTRAINT checkouts_check,
    ADD CONSTRAINT ck_checkouts_total
        CHECK (grand_total = merchandise_total + shipping_total - product_discount - shipping_discount);

-- The share of each order, so that refunding one order returns exactly what was paid for it
ALTER TABLE orders
    ADD COLUMN product_discount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD COLUMN shipping_discount NUMERIC(19, 2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_orders_discount CHECK (
        product_discount BETWEEN 0 AND subtotal AND shipping_discount BETWEEN 0 AND shipping_fee),
    ADD CONSTRAINT ck_orders_total
        CHECK (total = subtotal + shipping_fee - product_discount - shipping_discount);

CREATE TABLE checkout_coupons (
    checkout_id UUID NOT NULL REFERENCES checkouts (id),
    coupon_id UUID NOT NULL REFERENCES coupons (id),
    type VARCHAR(16) NOT NULL,
    discount NUMERIC(19, 2) NOT NULL,
    returned_at TIMESTAMPTZ,
    PRIMARY KEY (checkout_id, coupon_id),
    UNIQUE (checkout_id, type)
);
