-- Admins list the orders of everybody
CREATE INDEX idx_orders_newest ON orders (created_at DESC, id);
