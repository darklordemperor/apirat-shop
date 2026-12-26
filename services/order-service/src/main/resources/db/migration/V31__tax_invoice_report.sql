-- For the list of a shop, which is about one month
CREATE INDEX idx_tax_invoices_shop_issued ON tax_invoices (shop_id, issued_at);
