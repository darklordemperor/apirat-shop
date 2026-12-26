-- Which variants the other services were last told can be bought, so that they also hear when one size of many sells out
ALTER TABLE product_stock_states ADD COLUMN available_variants UUID[] NOT NULL DEFAULT '{}';

UPDATE product_stock_states s SET available_variants = i.variants
  FROM (SELECT product_id, array_agg(variant_id ORDER BY variant_id) AS variants
          FROM stock_items WHERE on_hand > reserved GROUP BY product_id) i
 WHERE i.product_id = s.product_id;

-- catalog-service takes all variants of a product in stock as in stock, so it has to hear about the products where that is
-- not true
INSERT INTO outbox_events (id, aggregate_type, aggregate_id, event_type, payload, created_at)
SELECT event.id, 'product', event.product_id, 'inventory.product-stock-changed.v1',
       jsonb_build_object(
           'eventId', event.id,
           'eventType', 'inventory.product-stock-changed.v1',
           'schemaVersion', 1,
           'occurredAt', now(),
           'requestId', NULL,
           'payload', jsonb_build_object(
               'productId', event.product_id, 'inStock', TRUE, 'availableVariantIds', to_jsonb(event.available_variants),
               'changedAt', now())),
       now()
  FROM (SELECT gen_random_uuid() AS id, s.product_id, s.available_variants
          FROM product_stock_states s
         WHERE s.available_variants <> '{}'
           AND EXISTS (SELECT 1 FROM stock_items i WHERE i.product_id = s.product_id AND i.on_hand <= i.reserved)) event;
