-- What a user wants to be told outside of the shop, and in which language
ALTER TABLE users
    ADD COLUMN order_emails BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN language VARCHAR(2) NOT NULL DEFAULT 'th' CHECK (language IN ('th', 'en'));

-- The mail server takes no part in transactions: an email waits here until it was sent.
CREATE TABLE waiting_emails (
    id UUID PRIMARY KEY,
    recipient_keycloak_sub VARCHAR(128) NOT NULL,
    kind VARCHAR(16) NOT NULL CHECK (kind IN ('PAID', 'SHIPPED', 'REFUNDED')),
    order_id UUID NOT NULL,
    shop_name VARCHAR(255) NOT NULL,
    product_name VARCHAR(255) NOT NULL,
    other_products INT NOT NULL,
    amount NUMERIC(12, 2),
    attempts INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_waiting_emails_due ON waiting_emails (next_attempt_at);
CREATE INDEX idx_waiting_emails_recipient ON waiting_emails (recipient_keycloak_sub);
