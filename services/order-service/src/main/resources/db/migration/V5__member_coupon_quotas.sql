-- Member coupons used by a customer in one month of the membership. user-service owns the months and the quota
CREATE TABLE member_coupon_quotas (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    period_start TIMESTAMPTZ NOT NULL,
    used INT NOT NULL CHECK (used >= 0),
    PRIMARY KEY (customer_keycloak_sub, period_start)
);

-- The month that a member coupon was counted in, so that a returned coupon also gives that use back
ALTER TABLE checkout_coupons ADD COLUMN quota_period_start TIMESTAMPTZ;
