-- What the customer chose and paid for; NULL for orders from before there was a choice
ALTER TABLE orders
    ADD COLUMN chosen_carrier VARCHAR(20),
    ADD COLUMN weight_grams INTEGER,
    ADD CHECK ((chosen_carrier IS NULL) = (weight_grams IS NULL));

-- The postal code is now asked for on its own and added at the end
ALTER TABLE checkouts ALTER COLUMN shipping_address TYPE VARCHAR(510);
