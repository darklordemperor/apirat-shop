-- What a customer took out of the cart to buy it another time
CREATE TABLE saved_items (
    customer_keycloak_sub VARCHAR(128) NOT NULL,
    variant_id UUID NOT NULL,
    quantity INT NOT NULL CHECK (quantity BETWEEN 1 AND 99),
    added_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (customer_keycloak_sub, variant_id)
);
