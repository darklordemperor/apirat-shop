-- Who may review what: everybody whose order with the product was completed
CREATE TABLE purchases (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    product_id UUID NOT NULL,
    completed_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_keycloak_sub, product_id)
);

CREATE TABLE reviews (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products (id),
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    -- Already shortened, like "s***i"
    reviewer_name VARCHAR(10) NOT NULL,
    stars SMALLINT NOT NULL CHECK (stars BETWEEN 1 AND 5),
    text VARCHAR(1000) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (product_id, customer_keycloak_sub)
);

CREATE INDEX idx_reviews_product_newest ON reviews (product_id, created_at DESC, id);

-- Counted again in the transaction that changes a review, so product lists need not read the reviews
ALTER TABLE products
    ADD COLUMN rating_count INT NOT NULL DEFAULT 0,
    ADD COLUMN rating_sum INT NOT NULL DEFAULT 0;
