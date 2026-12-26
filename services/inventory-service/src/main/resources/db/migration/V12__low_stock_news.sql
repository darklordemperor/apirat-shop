-- From how many units on the seller wants to hear about it: 0 for "only when it is sold out", null for never.
-- A product without a row has the same number as the default. low_told_at: when they last heard about it.
ALTER TABLE product_stock_states
    ADD COLUMN low_at INT DEFAULT 5 CHECK (low_at BETWEEN 0 AND 10000),
    ADD COLUMN low_told_at TIMESTAMPTZ;
