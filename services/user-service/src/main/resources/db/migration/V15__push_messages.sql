-- Browsers that show the news of a user while the website is closed. The endpoint is a secret address at the maker of the
-- browser, and the two keys are the browser's: only it can read what is sent there.
CREATE TABLE push_subscriptions (
    id UUID PRIMARY KEY,
    keycloak_sub VARCHAR(128) NOT NULL,
    endpoint VARCHAR(1000) NOT NULL UNIQUE,
    browser_key VARCHAR(100) NOT NULL,
    auth_secret VARCHAR(50) NOT NULL,
    language VARCHAR(2) NOT NULL CHECK (language IN ('th', 'en')),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_push_subscriptions_user ON push_subscriptions (keycloak_sub, created_at);

-- Like waiting_emails
CREATE TABLE waiting_pushes (
    notification_id UUID NOT NULL REFERENCES notifications (id) ON DELETE CASCADE,
    subscription_id UUID NOT NULL REFERENCES push_subscriptions (id) ON DELETE CASCADE,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (notification_id, subscription_id)
);

CREATE INDEX idx_waiting_pushes_due ON waiting_pushes (next_attempt_at);
CREATE INDEX idx_waiting_pushes_subscription ON waiting_pushes (subscription_id);

-- Tells the makers of browsers that a message is from this shop. Made at the first start; with another one, every browser
-- would have to subscribe again.
CREATE TABLE push_key (
    only_one BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (only_one),
    private_key BYTEA NOT NULL,
    public_key BYTEA NOT NULL
);
