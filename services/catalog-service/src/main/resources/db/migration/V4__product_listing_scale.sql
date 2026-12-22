-- The listing sorts by the lowest price of the active variants. Stored on the product, so that finding one page
-- does not need the variants of every product. The application writes it whenever it writes the variants.
ALTER TABLE products ADD COLUMN min_price NUMERIC(19, 2);

-- A deleted product has only retired variants
UPDATE products p
   SET min_price = COALESCE((
       SELECT COALESCE(min(v.price) FILTER (WHERE v.active), min(v.price))
         FROM product_variants v
        WHERE v.product_id = p.id
   ), 0);

ALTER TABLE products ALTER COLUMN min_price SET NOT NULL;

CREATE INDEX idx_products_price ON products (min_price, id) WHERE deleted_at IS NULL;

-- Makes "contains this text" searches (ILIKE '%text%') use an index
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE INDEX idx_products_name_trgm ON products USING gin (name gin_trgm_ops) WHERE deleted_at IS NULL;
