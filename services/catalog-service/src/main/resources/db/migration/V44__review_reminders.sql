-- When to ask a customer once for a review; null when that is done. Nobody is asked about what they bought before this.
ALTER TABLE purchases ADD COLUMN remind_at TIMESTAMPTZ;

CREATE INDEX idx_purchases_remind ON purchases (remind_at, customer_keycloak_sub) WHERE remind_at IS NOT NULL;
