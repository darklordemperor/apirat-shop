-- Null for orders that were not shipped, or were shipped before sellers had to say how
ALTER TABLE orders
    ADD COLUMN carrier VARCHAR(20),
    ADD COLUMN tracking_number VARCHAR(30),
    ADD CONSTRAINT orders_tracking_number_needs_carrier CHECK (tracking_number IS NULL OR carrier IS NOT NULL);
