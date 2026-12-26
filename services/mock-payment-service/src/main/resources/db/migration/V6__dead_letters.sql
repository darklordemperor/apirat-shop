-- Events that this service could not process, until an admin decides what happens to them
CREATE TABLE dead_letters (
    id UUID PRIMARY KEY,
    topic VARCHAR(128) NOT NULL,
    message_key TEXT,
    payload TEXT NOT NULL,
    error VARCHAR(1000) NOT NULL,
    source_partition INT NOT NULL,
    source_offset BIGINT NOT NULL,
    failed_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING' CHECK (status IN ('PENDING', 'REPLAYED', 'DISCARDED')),
    resolved_at TIMESTAMPTZ,
    resolved_by VARCHAR(128),
    -- Kafka may deliver a dead letter more than once
    UNIQUE (topic, source_partition, source_offset, failed_at)
);

CREATE INDEX idx_dead_letters_pending ON dead_letters (failed_at) WHERE status = 'PENDING';
CREATE INDEX idx_dead_letters_resolved ON dead_letters (resolved_at) WHERE resolved_at IS NOT NULL;
