CREATE TABLE shop_followers (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    shop_id UUID NOT NULL REFERENCES shops (id),
    followed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_keycloak_sub, shop_id)
);

CREATE INDEX idx_shop_followers_shop ON shop_followers (shop_id);

-- When the followers of a shop last heard of each kind of news
CREATE TABLE shop_news (
    shop_id UUID NOT NULL REFERENCES shops (id),
    kind VARCHAR(30) NOT NULL,
    sent_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (shop_id, kind)
);

-- Who bought this product, for "others also bought"
CREATE INDEX idx_purchases_product ON purchases (product_id, completed_at DESC);
