-- Finds checkouts that never got an answer about their stock
CREATE INDEX idx_checkouts_stock_undecided ON checkouts (created_at) WHERE status = 'PENDING_STOCK';
