CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    recipient_keycloak_sub VARCHAR(128) NOT NULL,
    -- The text is made from the kind and the columns below when it is shown
    kind VARCHAR(32) NOT NULL,
    order_id UUID,
    shop_name VARCHAR(100) NOT NULL,
    product_name VARCHAR(150),
    other_products INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ
);

CREATE INDEX idx_notifications_recipient ON notifications (recipient_keycloak_sub, created_at DESC);
CREATE INDEX idx_notifications_unread ON notifications (recipient_keycloak_sub) WHERE read_at IS NULL;
CREATE INDEX idx_notifications_age ON notifications (created_at);
