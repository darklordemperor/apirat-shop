ALTER TABLE orders
    ADD COLUMN cancel_reason VARCHAR(32),
    -- Only for orders cancelled after they were paid
    ADD COLUMN refund_status VARCHAR(16)
        CHECK (refund_status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED')),
    -- Starts the shipping and completion deadlines; refund progress does not move it
    ADD COLUMN status_changed_at TIMESTAMPTZ;

UPDATE orders SET status_changed_at = updated_at;
UPDATE orders SET cancel_reason = checkouts.cancel_reason
FROM checkouts WHERE checkouts.id = orders.checkout_id AND orders.status = 'CANCELLED';

ALTER TABLE orders ALTER COLUMN status_changed_at SET NOT NULL;

CREATE INDEX idx_orders_seller ON orders (seller_keycloak_sub, created_at DESC);
CREATE INDEX idx_orders_deadline ON orders (status, status_changed_at) WHERE status IN ('PAID', 'SHIPPED');
