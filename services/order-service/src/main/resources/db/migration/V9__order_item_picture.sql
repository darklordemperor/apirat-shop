-- The product picture at checkout; null for older orders and products without a picture
ALTER TABLE order_items ADD COLUMN image_url VARCHAR(300);
