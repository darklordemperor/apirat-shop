CREATE TABLE seller_applications (
    -- The approved application's id is also used as the shop id in catalog-service
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    shop_name VARCHAR(100) NOT NULL,
    description VARCHAR(1000) NOT NULL,
    phone VARCHAR(20) NOT NULL,
    pickup_address VARCHAR(500) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    rejection_reason VARCHAR(500),
    reviewed_by VARCHAR(128),
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL
);

-- One open or approved application per user; a rejected applicant may apply again
CREATE UNIQUE INDEX uq_seller_applications_active_user
    ON seller_applications (user_id)
    WHERE status IN ('PENDING', 'APPROVED');

CREATE INDEX idx_seller_applications_user_created ON seller_applications (user_id, created_at DESC);
CREATE INDEX idx_seller_applications_status_created ON seller_applications (status, created_at);
