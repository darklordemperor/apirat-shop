# Why does an old receipt keep the original product name?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A seller renames an item after purchase. Order service stores a snapshot of what the buyer agreed to, so reading history does not depend on a current listing.

```mermaid
flowchart TD
    A["Catalog details"] --> B["Copy on placement"]
    B --> C["Receipt reads order items"]
```

## How it works

[V2__cart_and_checkout.sql · L52–61](../../services/order-service/src/main/resources/db/migration/V2__cart_and_checkout.sql#L52-L61)

```sql
CREATE TABLE order_items (
    order_id UUID NOT NULL REFERENCES orders (id),
    variant_id UUID NOT NULL,
    product_id UUID NOT NULL,
    product_slug VARCHAR(120) NOT NULL,
    product_name VARCHAR(150) NOT NULL,
    option_label VARCHAR(400) NOT NULL,
    sku VARCHAR(64) NOT NULL,
    unit_price NUMERIC(19, 2) NOT NULL,
    quantity INT NOT NULL CHECK (quantity > 0),
```

The local order ID references orders. Variant and product IDs identify external records without cross-database constraints. Decimal unit prices and positive quantities preserve historical amounts. Later migrations extend the insert.

[JdbcCheckoutRepository.java · L105–113](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcCheckoutRepository.java#L105-L113)

```java
jdbcClient
        .sql("""
                INSERT INTO order_items
                    (order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                     unit_price, quantity, image_url, position, discount, bundle_id)
                VALUES (:orderId, :variantId, :productId, :slug, :name, :options, :sku,
                        :price, :quantity, :imageUrl, :position, :discount, :bundleId)
                """)
        .param("orderId", order.id())
```

## Failure and limits

A snapshot cannot indicate current stock. Reordering must obtain live offers again. A catalog rename should leave the stored label unchanged.

## How to check

Compare the original columns with the current insert and OrderRows reader. Look for image and discount fields added after V2.

Related · [What survives a failed placement?](transactions.md)

---

Previous · [Why can one shop appear twice on a receipt?](schema-history.md) · Next · [Does showing fifty orders need fifty item queries?](order-pages.md)
