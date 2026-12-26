-- Not null when the goods are a present: what to write to the recipient, which can be nothing
ALTER TABLE checkouts
    ADD COLUMN gift_message VARCHAR(300),
    ADD COLUMN gift_hides_prices BOOLEAN NOT NULL DEFAULT FALSE;

-- The customer sends all units of one variant back and gets another variant of the same product for them
CREATE TABLE order_exchanges (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL REFERENCES orders (id),
    variant_id UUID NOT NULL,
    replacement_variant_id UUID NOT NULL,
    replacement_option_label VARCHAR(400) NOT NULL,
    replacement_sku VARCHAR(64) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (
        status IN ('REQUESTED', 'ACCEPTED', 'SHIPPED', 'REFUSED', 'SOLD_OUT', 'EXPIRED', 'WITHDRAWN')),
    -- inventory-service keeps the replacement for the customer
    stock_reserved BOOLEAN NOT NULL DEFAULT FALSE,
    refusal VARCHAR(500),
    requested_at TIMESTAMPTZ NOT NULL,
    -- How the customer sends the units back
    carrier VARCHAR(20),
    tracking_number VARCHAR(30),
    FOREIGN KEY (order_id, variant_id) REFERENCES order_items (order_id, variant_id)
);

CREATE INDEX idx_order_exchanges_order ON order_exchanges (order_id, requested_at DESC);
-- One per order. Only when the replacement was sold out, the customer may ask for another one
CREATE UNIQUE INDEX idx_order_exchanges_once ON order_exchanges (order_id) WHERE status <> 'SOLD_OUT';

ALTER TABLE orders DROP CONSTRAINT orders_status_check;
ALTER TABLE orders ADD CONSTRAINT orders_status_check CHECK (status IN (
    'PENDING_STOCK', 'PENDING_PAYMENT', 'PAID', 'SHIPPED', 'EXCHANGE_REQUESTED', 'EXCHANGE_ACCEPTED',
    'RETURN_REQUESTED', 'RETURN_DISPUTED', 'RETURNED', 'COMPLETED', 'CANCELLED')) NOT VALID;
ALTER TABLE orders VALIDATE CONSTRAINT orders_status_check;

CREATE INDEX idx_orders_exchanging ON orders (status, status_changed_at)
    WHERE status IN ('EXCHANGE_REQUESTED', 'EXCHANGE_ACCEPTED');
