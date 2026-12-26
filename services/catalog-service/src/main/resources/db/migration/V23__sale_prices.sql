-- One period per product, and a lower price for each variant that takes part
ALTER TABLE products
    ADD COLUMN sale_starts_at TIMESTAMPTZ,
    ADD COLUMN sale_ends_at TIMESTAMPTZ,
    -- Whether min_price is the one of the sale. A job changes both when a sale starts or ends.
    ADD COLUMN sale_running BOOLEAN NOT NULL DEFAULT FALSE,
    ADD CONSTRAINT ck_products_sale_period CHECK (
        (sale_starts_at IS NULL AND sale_ends_at IS NULL) OR sale_starts_at < sale_ends_at);

ALTER TABLE product_variants
    ADD COLUMN sale_price NUMERIC(19, 2) CHECK (sale_price > 0 AND sale_price < price);

CREATE INDEX idx_products_sale ON products (sale_ends_at) WHERE sale_ends_at IS NOT NULL AND deleted_at IS NULL;
