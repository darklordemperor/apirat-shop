-- Every change of the units on hand. Reserving some for a checkout is none: they are still there.
CREATE TABLE stock_movements (
    id BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    variant_id UUID NOT NULL REFERENCES stock_items (variant_id),
    reason VARCHAR(16) NOT NULL CHECK (reason IN ('OPENED', 'COUNTED', 'SOLD', 'CANCELLED', 'RETURNED')),
    change INT NOT NULL CHECK (change <> 0),
    on_hand_after INT NOT NULL,
    -- For units that were sold or came back; null for sales from before this was known
    order_id UUID,
    -- Who counted. Null for everything else, and once the person deleted their account
    actor_keycloak_sub VARCHAR(128),
    actor_name VARCHAR(255),
    changed_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_stock_movements_variant ON stock_movements (variant_id, id DESC);
CREATE INDEX idx_stock_movements_actor ON stock_movements (actor_keycloak_sub) WHERE actor_keycloak_sub IS NOT NULL;
