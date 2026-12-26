ALTER TABLE notifications
    -- For news about a product
    ADD COLUMN product_slug VARCHAR(120),
    ADD COLUMN price NUMERIC(19, 2);

-- As their last login said, to know whom to tell when an admin is needed. It grants nothing.
ALTER TABLE users ADD COLUMN is_admin BOOLEAN NOT NULL DEFAULT FALSE;
CREATE INDEX idx_users_admins ON users (keycloak_sub) WHERE is_admin;
