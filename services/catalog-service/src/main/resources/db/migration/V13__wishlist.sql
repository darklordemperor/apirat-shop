-- Products a customer wants to find again. Blocked and deleted ones stay, but are not shown.
CREATE TABLE wishlist_items (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    product_id UUID NOT NULL REFERENCES products (id),
    added_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_keycloak_sub, product_id)
);
