-- Where these records differ from those of order-service. An admin looks into them; nothing is corrected by itself.
CREATE TABLE book_differences (
    id UUID PRIMARY KEY,
    checkout_id UUID NOT NULL,
    kind VARCHAR(32) NOT NULL,
    reference_id UUID NOT NULL,
    -- As text, because it can be an amount, a number of units or a status. Null means nothing
    expected VARCHAR(200),
    found VARCHAR(200),
    found_at TIMESTAMPTZ NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL,
    settled_at TIMESTAMPTZ,
    settled_by VARCHAR(128),
    note VARCHAR(500),
    UNIQUE (checkout_id, kind, reference_id)
);

CREATE INDEX idx_book_differences_open ON book_differences (found_at, id) WHERE settled_at IS NULL;

CREATE TABLE book_checks (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    last_checked_at TIMESTAMPTZ NOT NULL
);

-- Open ones are few, however many checkouts there were
CREATE INDEX idx_reservations_open ON reservations (checkout_id) WHERE status = 'RESERVED';
CREATE INDEX idx_stock_movements_order ON stock_movements (order_id) WHERE order_id IS NOT NULL;
