ALTER TABLE coupons
    -- Without one, the coupon can be used as soon as it was created
    ADD COLUMN starts_at TIMESTAMPTZ,
    -- Without one, only usage_limit counts
    ADD COLUMN per_customer_limit INT CHECK (per_customer_limit > 0),
    ADD CONSTRAINT ck_coupons_period CHECK (starts_at < expires_at);
