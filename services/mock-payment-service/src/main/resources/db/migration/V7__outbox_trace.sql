-- The trace an event belongs to, as a W3C traceparent. Null when no request caused it.
ALTER TABLE outbox_events ADD COLUMN trace_parent VARCHAR(55);
