-- Replicated from inventory-service, to find products by a size that can be sent now. It tells which variants of the
-- products in stock are sold out; new variants have no stock yet.
ALTER TABLE product_variants ADD COLUMN in_stock BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE product_variants v SET in_stock = TRUE FROM products p WHERE p.id = v.product_id AND p.in_stock;
