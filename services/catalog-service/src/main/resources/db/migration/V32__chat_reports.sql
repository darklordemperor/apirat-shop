-- Nobody can write in a conversation that an admin closed
ALTER TABLE conversations ADD COLUMN closed_at TIMESTAMPTZ;

-- Admins can read a conversation only while one of these is open, and only as far as it went when it was reported.
CREATE TABLE chat_reports (
    id UUID PRIMARY KEY,
    conversation_id UUID NOT NULL REFERENCES conversations (id) ON DELETE CASCADE,
    by_shop BOOLEAN NOT NULL,
    reason VARCHAR(500) NOT NULL,
    until_message_id BIGINT NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'DISMISSED', 'CLOSED_CHAT')),
    created_at TIMESTAMPTZ NOT NULL,
    decided_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_chat_reports_open ON chat_reports (conversation_id, by_shop) WHERE status = 'OPEN';
CREATE INDEX idx_chat_reports_open ON chat_reports (created_at, id) WHERE status = 'OPEN';
