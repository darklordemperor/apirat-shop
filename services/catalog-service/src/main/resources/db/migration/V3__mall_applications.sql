CREATE TABLE mall_applications (
    id UUID PRIMARY KEY,
    shop_id UUID NOT NULL REFERENCES shops (id),
    statement VARCHAR(1000) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'REVOKED')),
    -- Why it was rejected or revoked; the seller sees it
    decision_reason VARCHAR(500),
    decided_by VARCHAR(128),
    decided_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);

-- One open or approved application per shop; after a rejection or removal the shop may apply again
CREATE UNIQUE INDEX uq_mall_applications_active_shop
    ON mall_applications (shop_id)
    WHERE status IN ('PENDING', 'APPROVED');

CREATE INDEX idx_mall_applications_shop_created ON mall_applications (shop_id, created_at DESC);
CREATE INDEX idx_mall_applications_status_created ON mall_applications (status, created_at);
