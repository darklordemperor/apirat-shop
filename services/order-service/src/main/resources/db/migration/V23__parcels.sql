-- Where a parcel is. The carrier is simulated: a job moves each parcel on when next_step_at is reached.
CREATE TABLE parcels (
    order_id UUID NOT NULL REFERENCES orders (id),
    -- Whether it goes back to the shop
    is_return BOOLEAN NOT NULL,
    -- When it reached the first, second, ... step
    reached_at TIMESTAMPTZ[] NOT NULL DEFAULT '{}',
    -- NULL once it was delivered
    next_step_at TIMESTAMPTZ,
    PRIMARY KEY (order_id, is_return)
);

CREATE INDEX idx_parcels_due ON parcels (next_step_at) WHERE next_step_at IS NOT NULL;

INSERT INTO parcels (order_id, is_return, next_step_at)
SELECT id, FALSE, now() FROM orders WHERE status = 'SHIPPED' AND carrier <> 'SHOP';

ALTER TABLE order_returns
    ADD COLUMN carrier VARCHAR(20),
    ADD COLUMN tracking_number VARCHAR(30),
    ADD CHECK ((carrier IS NULL) = (tracking_number IS NULL));
