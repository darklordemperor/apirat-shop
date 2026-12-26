-- What the other services were last told about each product. One row to lock per product, so that two sales of
-- different variants cannot both miss that the product just sold out.
CREATE TABLE product_stock_states (
    product_id UUID PRIMARY KEY,
    in_stock BOOLEAN NOT NULL
);

INSERT INTO product_stock_states (product_id, in_stock)
SELECT product_id, bool_or(on_hand > reserved) FROM stock_items GROUP BY product_id;

-- catalog-service takes its existing products as in stock, so it only has to hear about the others
INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, payload, created_at)
SELECT event.id, 'product', event.product_id, 'inventory.product-stock-changed.v1',
       jsonb_build_object(
           'eventId', event.id,
           'eventType', 'inventory.product-stock-changed.v1',
           'schemaVersion', 1,
           'occurredAt', now(),
           'requestId', NULL,
           'payload', jsonb_build_object('productId', event.product_id, 'inStock', FALSE, 'changedAt', now())),
       now()
  FROM (SELECT gen_random_uuid() AS id, product_id FROM product_stock_states WHERE NOT in_stock) event;
