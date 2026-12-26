# Why can one shop appear twice on a receipt?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A reader of the original schema would expect only one order per seller. Flyway applies later SQL in version order and changes that constraint.

```mermaid
flowchart TD
    A["Original unique pair"] --> B["Flyway V32"]
    B --> C["Multiple parcels per shop"]
```

## How it works

[V2__cart_and_checkout.sql · L43–47](../../services/order-service/src/main/resources/db/migration/V2__cart_and_checkout.sql#L43-L47)

```sql
    total NUMERIC(19, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (checkout_id, shop_id)
);
```

The earlier unique pair disappears in V32. The lookup index remains nonunique so a shop can split available goods and pre-orders. The order ID remains the individual identity.

[V32__separate_parcels.sql · L1–3](../../services/order-service/src/main/resources/db/migration/V32__separate_parcels.sql#L1-L3)

```sql
-- A customer can have the goods that a shop has sent first, and its pre-orders later as an order of their own
ALTER TABLE orders DROP CONSTRAINT orders_checkout_id_shop_id_key;
CREATE INDEX idx_orders_checkout ON orders (checkout_id);
```

## Failure and limits

Consumers assuming a single order per shop can lose a parcel. During rolling upgrades check what older code expects as well as whether the SQL succeeds.

## How to check

Read V32 after V2 and check the separate shipment test in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Follow order IDs rather than collapsing rows by shop.

Related · [Does showing fifty orders need fifty item queries?](order-pages.md)

---

Previous · [What if a member cannot afford automatic renewal?](renewal.md) · Next · [Why does an old receipt keep the original product name?](snapshots.md)
