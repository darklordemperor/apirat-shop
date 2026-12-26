-- Customers can order until the day before, and the shop starts to send on it. Null for products that are there.
-- How many units the shop accepts is their stock.
ALTER TABLE products ADD COLUMN preorder_ships_on DATE;
