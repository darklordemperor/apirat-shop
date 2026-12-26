-- The day from which the shop sends an order with something that it does not have yet. The time that it has to send
-- the order begins on that day.
ALTER TABLE orders ADD COLUMN ships_on DATE;
