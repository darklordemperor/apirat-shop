-- What admins did: written once, never changed. Names are copies, so an entry stays readable after a rename.
CREATE TABLE admin_actions (
    id UUID PRIMARY KEY,
    admin_keycloak_sub VARCHAR(128) NOT NULL,
    admin_name VARCHAR(255) NOT NULL,
    action VARCHAR(32) NOT NULL,
    target_id UUID NOT NULL,
    target_name VARCHAR(255) NOT NULL,
    reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_admin_actions_newest ON admin_actions (created_at DESC, id);
