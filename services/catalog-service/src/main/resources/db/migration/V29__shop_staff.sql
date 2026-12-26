-- Who may act for which seller, copied from user-service. Without permissions they no longer may.
CREATE TABLE shop_staff (
    staff_keycloak_sub VARCHAR(128) PRIMARY KEY,
    owner_keycloak_sub VARCHAR(128) NOT NULL,
    permissions TEXT[] NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL
);
