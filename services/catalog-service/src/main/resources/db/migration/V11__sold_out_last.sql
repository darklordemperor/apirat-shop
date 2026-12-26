-- Replicated from inventory-service, to list sold-out products last. Existing products count as in stock until it
-- says otherwise; new ones have no stock yet.
ALTER TABLE products
    ADD COLUMN in_stock BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN stock_changed_at TIMESTAMPTZ;
ALTER TABLE products ALTER COLUMN in_stock SET DEFAULT FALSE;

-- One index per public order. idx_products_newest stays for the list of the admins.
DROP INDEX idx_products_price;
CREATE INDEX idx_products_public_newest ON products (in_stock DESC, created_at DESC, id) WHERE deleted_at IS NULL;
CREATE INDEX idx_products_public_cheapest ON products (in_stock DESC, min_price, id) WHERE deleted_at IS NULL;
CREATE INDEX idx_products_public_priciest ON products (in_stock DESC, min_price DESC, id) WHERE deleted_at IS NULL;
