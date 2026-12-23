-- What a customer wants to return, which can be a part of the order
CREATE TABLE order_return_items (
    order_id UUID NOT NULL REFERENCES order_returns (order_id),
    variant_id UUID NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
    -- How many of them the seller put back on sale
    restocked INT NOT NULL DEFAULT 0,
    PRIMARY KEY (order_id, variant_id),
    FOREIGN KEY (order_id, variant_id) REFERENCES order_items (order_id, variant_id),
    CHECK (restocked BETWEEN 0 AND quantity)
);

ALTER TABLE order_returns
    -- Price of these items before discounts, and what the customer gets back for them
    ADD COLUMN items_amount NUMERIC(19, 2),
    ADD COLUMN refund_amount NUMERIC(19, 2),
    -- The seller says once what can be sold again
    ADD COLUMN restocked_at TIMESTAMPTZ;

-- Until now an order was always returned as a whole
INSERT INTO order_return_items (order_id, variant_id, quantity)
SELECT r.order_id, i.variant_id, i.quantity
FROM order_returns r JOIN order_items i ON i.order_id = r.order_id;

UPDATE order_returns r SET items_amount = o.subtotal, refund_amount = o.total
FROM orders o WHERE o.id = r.order_id;

ALTER TABLE order_returns
    ALTER COLUMN items_amount SET NOT NULL,
    ALTER COLUMN refund_amount SET NOT NULL;
