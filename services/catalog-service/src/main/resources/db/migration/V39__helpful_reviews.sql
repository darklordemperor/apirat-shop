-- Customers say which reviews helped them, and those come first
CREATE TABLE review_votes (
    review_id UUID NOT NULL REFERENCES reviews (id) ON DELETE CASCADE,
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    PRIMARY KEY (review_id, customer_keycloak_sub)
);

CREATE INDEX idx_review_votes_customer ON review_votes (customer_keycloak_sub);

-- The number of votes, changed in the same transaction
ALTER TABLE reviews ADD COLUMN helpful_count INT NOT NULL DEFAULT 0 CHECK (helpful_count >= 0);

CREATE INDEX idx_reviews_product_helpful ON reviews (product_id, helpful_count DESC, created_at DESC, id);
DROP INDEX idx_reviews_product_newest;
