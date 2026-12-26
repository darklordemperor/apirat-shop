-- The customer pays the carrier for each parcel. The order is PAID, that is ready to be sent, before anybody has the money.
ALTER TABLE checkouts ADD COLUMN cash_on_delivery BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE orders
    ADD COLUMN cash_on_delivery BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN cash_collected_at TIMESTAMPTZ;

-- Sellers also see cancelled orders without a refund when they were to be paid in cash
CREATE INDEX idx_orders_seller_page ON orders (seller_keycloak_sub, created_at DESC, id)
    INCLUDE (status, refund_status, cash_on_delivery);
DROP INDEX idx_orders_of_seller;
