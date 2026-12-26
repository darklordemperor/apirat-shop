-- A refund that did not go through is tried again by itself. next_retry_at is empty once it succeeded, and once
-- the automatic retries are used up: then somebody has to look at it.
ALTER TABLE refunds
    ADD COLUMN automatic_retries INT NOT NULL DEFAULT 0,
    ADD COLUMN next_retry_at TIMESTAMPTZ;

UPDATE refunds SET next_retry_at = now() WHERE status <> 'SUCCEEDED';

CREATE INDEX idx_refunds_retry ON refunds (next_retry_at) WHERE next_retry_at IS NOT NULL;
CREATE INDEX idx_refunds_given_up ON refunds (id) WHERE status <> 'SUCCEEDED' AND next_retry_at IS NULL;
