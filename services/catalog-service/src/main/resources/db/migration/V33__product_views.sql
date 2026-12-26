-- How often the page of a product was opened on a day in Thailand. Nobody is named: it only tells sellers what draws
-- attention. The browser counts a product once per visit.
CREATE TABLE product_views (
    product_id UUID NOT NULL REFERENCES products (id),
    day DATE NOT NULL,
    views INT NOT NULL CHECK (views > 0),
    PRIMARY KEY (product_id, day)
);
