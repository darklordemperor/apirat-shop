-- Admins look for the orders of a phone number
CREATE INDEX idx_checkouts_recipient_phone ON checkouts (recipient_phone);

-- Counts and lists the orders of a shop without reading them
CREATE INDEX idx_orders_of_seller ON orders (seller_keycloak_sub, created_at DESC, id) INCLUDE (status, refund_status);
DROP INDEX idx_orders_seller;

-- What nobody can see any more is deleted every day
CREATE INDEX idx_cart_additions_day ON cart_additions (day);
