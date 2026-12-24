-- Simulated: no tax office accepts them. The numbers of a shop have no gaps and start again every year.
CREATE TABLE tax_invoice_numbers (
    shop_id UUID NOT NULL,
    year INT NOT NULL,
    last_number INT NOT NULL,
    PRIMARY KEY (shop_id, year)
);

CREATE TABLE tax_invoices (
    order_id UUID PRIMARY KEY REFERENCES orders (id),
    shop_id UUID NOT NULL,
    number VARCHAR(20) NOT NULL,
    buyer_name VARCHAR(200) NOT NULL,
    buyer_tax_id VARCHAR(13) NOT NULL,
    buyer_address VARCHAR(500) NOT NULL,
    net NUMERIC(19, 2) NOT NULL,
    vat NUMERIC(19, 2) NOT NULL,
    total NUMERIC(19, 2) NOT NULL CHECK (total > 0),
    issued_at TIMESTAMPTZ NOT NULL,
    UNIQUE (shop_id, number),
    CHECK (total = net + vat)
);
