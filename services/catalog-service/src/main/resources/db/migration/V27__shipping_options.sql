-- What the customers of a shop can choose from, the usual one first. Always read and written as a whole.
ALTER TABLE shops ADD COLUMN shipping_options JSONB;

-- Until now the fee was the same everywhere and for every weight, and the shop chose the carrier
UPDATE shops SET shipping_options = jsonb_build_array(jsonb_build_object(
    'carrier', 'OTHER', 'baseFee', shipping_fee, 'upcountryExtra', 0, 'remoteExtra', 0, 'extraKgFee', 0));

ALTER TABLE shops
    ALTER COLUMN shipping_options SET NOT NULL,
    ALTER COLUMN shipping_options SET DEFAULT
        '[{"carrier": "OTHER", "baseFee": 0, "upcountryExtra": 0, "remoteExtra": 0, "extraKgFee": 0}]',
    ADD CHECK (jsonb_array_length(shipping_options) > 0),
    DROP COLUMN shipping_fee;

-- With the packaging. Nobody was asked for it before.
ALTER TABLE products ADD COLUMN weight_grams INTEGER NOT NULL DEFAULT 500 CHECK (weight_grams > 0);
