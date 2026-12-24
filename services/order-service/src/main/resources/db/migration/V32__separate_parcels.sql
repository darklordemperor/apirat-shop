-- A customer can have the goods that a shop has sent first, and its pre-orders later as an order of their own
ALTER TABLE orders DROP CONSTRAINT orders_checkout_id_shop_id_key;
CREATE INDEX idx_orders_checkout ON orders (checkout_id);
