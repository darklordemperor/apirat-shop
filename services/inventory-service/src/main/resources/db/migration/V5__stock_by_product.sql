-- Product lists ask which products are sold out
CREATE INDEX idx_stock_items_product ON stock_items (product_id);
