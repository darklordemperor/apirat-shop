-- A draft is hidden and was never on sale. Any hidden product can come on sale by itself at publish_at.
ALTER TABLE products
    ADD COLUMN draft BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN publish_at TIMESTAMPTZ;

CREATE INDEX idx_products_publish_at ON products (publish_at) WHERE publish_at IS NOT NULL;
