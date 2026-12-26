-- A shipped order can be returned until the customer confirms it, which is when the seller is paid
ALTER TABLE orders DROP CONSTRAINT orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check CHECK (status IN (
    'PENDING_STOCK', 'PENDING_PAYMENT', 'PAID', 'SHIPPED', 'RETURN_REQUESTED', 'RETURN_DISPUTED', 'RETURNED',
    'COMPLETED', 'CANCELLED'));

DROP INDEX idx_orders_deadline;
CREATE INDEX idx_orders_deadline ON orders (status, status_changed_at)
    WHERE status IN ('PAID', 'SHIPPED', 'RETURN_REQUESTED', 'RETURN_DISPUTED');

CREATE TABLE order_returns (
    order_id UUID PRIMARY KEY REFERENCES orders (id),
    reason VARCHAR(500) NOT NULL,
    -- How the customer wants the money back, kept until the return is accepted
    refund_to_wallet BOOLEAN NOT NULL,
    simulated_refund_outcome VARCHAR(16) NOT NULL,
    -- Why the seller refused, and what an admin said then
    refusal VARCHAR(500),
    decision VARCHAR(500),
    requested_at TIMESTAMPTZ NOT NULL
);

-- What admins did: written once, never changed. Names are copies, so an entry stays readable after a rename.
CREATE TABLE admin_actions (
    id UUID PRIMARY KEY,
    admin_keycloak_sub VARCHAR(128) NOT NULL,
    admin_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    target_id UUID NOT NULL,
    target_name VARCHAR(255) NOT NULL,
    reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_admin_actions_newest ON admin_actions (created_at DESC, id);
