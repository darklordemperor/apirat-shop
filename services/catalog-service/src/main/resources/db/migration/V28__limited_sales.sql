-- A sale can be limited to a number of units, together and per customer. order-service counts them; the copy here only
-- decides which price is shown.
ALTER TABLE products
    ADD COLUMN sale_quantity INTEGER CHECK (sale_quantity > 0),
    ADD COLUMN sale_per_customer INTEGER CHECK (sale_per_customer > 0),
    ADD COLUMN sale_claimed INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN sale_claim_revision BIGINT NOT NULL DEFAULT 0;
