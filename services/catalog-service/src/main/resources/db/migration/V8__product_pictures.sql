-- Pictures that sellers uploaded. products.image_url points to the current one; a few older ones are kept
-- because orders show the picture of the day they were placed.
CREATE TABLE product_pictures (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    content_type VARCHAR(20) NOT NULL,
    content BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL
);

-- Pictures are compressed already
ALTER TABLE product_pictures ALTER COLUMN content SET STORAGE EXTERNAL;

CREATE INDEX idx_product_pictures_product ON product_pictures (product_id, created_at DESC);
