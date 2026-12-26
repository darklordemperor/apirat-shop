-- Coupons that customers put aside. Everybody can use a coupon without collecting it: this is a list to find them again,
-- and a reason to remind somebody. Entries go when the coupon expires.
CREATE TABLE collected_coupons (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    coupon_id UUID NOT NULL REFERENCES coupons (id),
    collected_at TIMESTAMPTZ NOT NULL,
    -- When the customer was told that the coupon expires soon
    told_at TIMESTAMPTZ,
    PRIMARY KEY (customer_keycloak_sub, coupon_id)
);

CREATE INDEX idx_collected_coupons_coupon ON collected_coupons (coupon_id) WHERE told_at IS NULL;
