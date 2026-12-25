# Does showing fifty orders need fifty item queries?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A seller opens a long order history. A page query chooses IDs before fetching details and a batch lookup groups their lines.

```mermaid
flowchart TD
    A["Filtered page IDs"] --> B["Batch item lookup"]
    B --> C["Group by order ID"]
```

## How it works

[JdbcOrderRepository.java · L146–156](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcOrderRepository.java#L146-L156)

```java
String inOrder = "ORDER BY " + orderBy + ", o.id";
// The page is cut first. Otherwise everything about the orders of all pages before it is read, too
List<Order> orders = jdbcClient
        .sql(OrderRows.SELECT + "WHERE o.id IN (SELECT o.id FROM orders o " + where + inOrder
                + " LIMIT :limit OFFSET :offset) " + inOrder)
        .params(params)
        .param("limit", size)
        .param("offset", (long) page * size)
        .query(rows::mapOrder)
        .list();
return new OrderPage(rows.withItems(orders), page, size, total);
```

The order query binds limit and offset and adds ID for ties. The row reader fetches items with one IN query. Return items use a second grouped lookup. This avoids one query per order.

[OrderRows.java · L57–69](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/OrderRows.java#L57-L69)

```java
List<Order> withItems(List<Order> orders) {
    if (orders.isEmpty()) {
        return orders;
    }
    Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
    jdbcClient
            .sql("""
                    SELECT order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                           unit_price, quantity, image_url, discount, bundle_id
                    FROM order_items WHERE order_id IN (:ids)
                    ORDER BY position
                    """)
            .param("ids", orders.stream().map(Order::id).toList())
```

## Failure and limits

Deep offsets still cost work and new records can shift later pages. V34 adds a seller and time index with included status fields. Index presence alone cannot establish latency.

## How to check

Inspect V34 and withItems. Check the empty-page return before the IN query and the map keyed by order ID. No query plan was measured here.

Related · [Why can one shop appear twice on a receipt?](schema-history.md)

---

Previous · [Why does an old receipt keep the original product name?](snapshots.md) · Next · [What survives a failed placement?](transactions.md)
