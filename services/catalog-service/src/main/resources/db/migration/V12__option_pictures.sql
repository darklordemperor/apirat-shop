-- A picture for a value of the first option group, such as one per color. Products and variants without one show
-- the picture of the product.
CREATE TABLE product_option_pictures (
    product_id UUID NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    option_value VARCHAR(50) NOT NULL,
    image_url VARCHAR(500) NOT NULL,
    PRIMARY KEY (product_id, option_value)
);

-- Kept apart when old uploads are deleted
ALTER TABLE product_pictures ADD COLUMN for_option BOOLEAN NOT NULL DEFAULT FALSE;
