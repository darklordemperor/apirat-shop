-- A category can belong to another one, which then has none above it: there are two levels
ALTER TABLE categories ADD COLUMN parent_id UUID REFERENCES categories (id), ADD CHECK (parent_id <> id);

-- How many customers bought the product and kept it, to list what sells best first. A row of purchases can go, when an
-- admin deletes a review or somebody their account, but the sale was one all the same.
ALTER TABLE products ADD COLUMN buyer_count INT NOT NULL DEFAULT 0;
UPDATE products p SET buyer_count = b.buyers
  FROM (SELECT product_id, count(*) AS buyers FROM purchases GROUP BY product_id) b
 WHERE b.product_id = p.id;

CREATE INDEX idx_products_public_bestselling ON products (in_stock DESC, buyer_count DESC, id) WHERE deleted_at IS NULL;
-- The same expression as RATING_SCORE in JdbcProductSearch
CREATE INDEX idx_products_public_rated ON products (
    in_stock DESC,
    (CASE WHEN rating_count = 0 THEN 0 ELSE (rating_sum + 17.5) / (rating_count + 5) END) DESC,
    id) WHERE deleted_at IS NULL;

-- To find the products with a size or a color. PostgreSQL also learns from them how common each one is, and without that
-- it reads all products first.
CREATE INDEX idx_product_option_groups_name ON product_option_groups (lower(name));
CREATE INDEX idx_product_option_values_value ON product_option_values (lower(value));

-- Facts such as the material, and the measures of each size. Always read and written as a whole.
ALTER TABLE products
    ADD COLUMN specs JSONB NOT NULL DEFAULT '[]',
    ADD COLUMN size_chart JSONB;
