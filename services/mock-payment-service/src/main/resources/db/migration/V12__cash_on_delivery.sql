-- What carriers collected, once for each parcel. Together they are the payment of the checkout.
CREATE TABLE cash_collections (
    order_id UUID PRIMARY KEY,
    payment_id UUID NOT NULL REFERENCES payments (id),
    amount NUMERIC(19, 2) NOT NULL CHECK (amount >= 0),
    collected_at TIMESTAMPTZ NOT NULL
);
