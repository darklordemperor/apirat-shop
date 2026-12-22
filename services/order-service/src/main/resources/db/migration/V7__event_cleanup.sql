-- For the job that deletes old events
CREATE INDEX idx_order_outbox_published ON outbox_events (published_at) WHERE published_at IS NOT NULL;
CREATE INDEX idx_order_processed_events_age ON processed_events (processed_at);
