-- What people think an admin should look at: a product, or one review of it. Reports of a deleted review go with it.
CREATE TABLE content_reports (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL REFERENCES products (id) ON DELETE CASCADE,
    review_id UUID REFERENCES reviews (id) ON DELETE CASCADE,
    reporter_keycloak_sub VARCHAR(128) NOT NULL,
    category VARCHAR(16) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'OPEN' CHECK (status IN ('OPEN', 'DISMISSED', 'REMOVED')),
    created_at TIMESTAMPTZ NOT NULL,
    decided_at TIMESTAMPTZ
);

CREATE UNIQUE INDEX uq_content_reports_open
    ON content_reports (product_id, review_id, reporter_keycloak_sub) NULLS NOT DISTINCT WHERE status = 'OPEN';
CREATE INDEX idx_content_reports_reporter ON content_reports (reporter_keycloak_sub);
CREATE INDEX idx_content_reports_review ON content_reports (review_id) WHERE review_id IS NOT NULL;
