-- Orders of this amount or more are sent for free; null when the shop never does that
ALTER TABLE shops ADD COLUMN free_shipping_from NUMERIC(19, 2) CHECK (free_shipping_from > 0);
