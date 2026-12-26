CREATE TABLE shop_staff (
    id UUID PRIMARY KEY,
    owner_keycloak_sub VARCHAR(128) NOT NULL REFERENCES users (keycloak_sub),
    staff_keycloak_sub VARCHAR(128) NOT NULL REFERENCES users (keycloak_sub),
    permissions TEXT[] NOT NULL CHECK (cardinality(permissions) > 0),
    invited_at TIMESTAMPTZ NOT NULL,
    -- Null while the invitation is not answered
    accepted_at TIMESTAMPTZ,
    UNIQUE (owner_keycloak_sub, staff_keycloak_sub)
);

-- Everybody works for one shop at most
CREATE UNIQUE INDEX uq_shop_staff_accepted ON shop_staff (staff_keycloak_sub) WHERE accepted_at IS NOT NULL;
CREATE INDEX idx_shop_staff_person ON shop_staff (staff_keycloak_sub);
