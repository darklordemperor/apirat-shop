-- Local copy of user moderation state, to cancel what a blocked seller has not shipped. Kept for every user,
-- because order-service does not know who sells before the first order.
CREATE TABLE user_block_states (
    keycloak_sub VARCHAR(128) PRIMARY KEY,
    blocked BOOLEAN NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_user_block_states_blocked ON user_block_states (keycloak_sub) WHERE blocked;
CREATE INDEX idx_orders_seller_unshipped ON orders (seller_keycloak_sub) WHERE status IN ('PENDING_PAYMENT', 'PAID');
