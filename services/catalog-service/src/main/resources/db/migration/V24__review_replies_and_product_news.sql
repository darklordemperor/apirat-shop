ALTER TABLE reviews
    ADD COLUMN seller_reply VARCHAR(1000),
    ADD COLUMN seller_replied_at TIMESTAMPTZ,
    ADD CONSTRAINT chk_reviews_reply CHECK ((seller_reply IS NULL) = (seller_replied_at IS NULL));

-- When customers with a product on their wishlist were last told something about it
CREATE TABLE wishlist_news (
    product_id UUID NOT NULL REFERENCES products (id),
    kind VARCHAR(32) NOT NULL,
    sent_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (product_id, kind)
);

CREATE INDEX idx_wishlist_items_product ON wishlist_items (product_id);
