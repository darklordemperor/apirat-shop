-- How often a product was put into a cart on a day in Thailand, whoever did it. More units of the same do not count.
CREATE TABLE cart_additions (
    product_id UUID NOT NULL,
    day DATE NOT NULL,
    seller_keycloak_sub VARCHAR(128) NOT NULL,
    times INT NOT NULL CHECK (times > 0),
    PRIMARY KEY (product_id, day)
);

CREATE INDEX idx_cart_additions_seller ON cart_additions (seller_keycloak_sub, day);
