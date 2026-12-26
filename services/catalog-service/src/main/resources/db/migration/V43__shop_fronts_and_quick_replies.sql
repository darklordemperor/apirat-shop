-- What a shop shows on its own page: a wide picture, the products it recommends, and groups of its products
CREATE TABLE shop_covers (
    shop_id UUID PRIMARY KEY REFERENCES shops (id),
    picture_id UUID NOT NULL UNIQUE,
    content_type VARCHAR(20) NOT NULL,
    has_small BOOLEAN NOT NULL
);

CREATE TABLE shop_featured_products (
    shop_id UUID NOT NULL REFERENCES shops (id),
    product_id UUID NOT NULL REFERENCES products (id),
    position INT NOT NULL,
    PRIMARY KEY (shop_id, product_id)
);

CREATE TABLE shop_groups (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL REFERENCES shops (id),
    name VARCHAR(50) NOT NULL,
    position INT NOT NULL
);

CREATE INDEX idx_shop_groups_shop ON shop_groups (shop_id, position);

CREATE TABLE shop_group_products (
    group_id UUID NOT NULL REFERENCES shop_groups (id) ON DELETE CASCADE,
    product_id UUID NOT NULL REFERENCES products (id),
    position INT NOT NULL,
    PRIMARY KEY (group_id, product_id)
);

-- Answers that a shop often gives in its chats. Always read and written as a whole.
ALTER TABLE shops ADD COLUMN quick_replies TEXT[] NOT NULL DEFAULT '{}';
