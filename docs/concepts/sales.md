# Why does the sales dashboard differ from wallet deposits?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

The dashboard groups orders by placement date. A seller wallet records settlement after completion, potentially on another day.

```mermaid
flowchart TD
    A["Seller and date range"] --> B["Filter by order status"]
    B --> C["Aggregate product activity"]
```

## How it works

[JdbcSalesReport.java · L18–25](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcSalesReport.java#L18-L25)

```java
private static final String PLACED = """
        o.seller_keycloak_sub = :sub
          AND o.created_at >= CAST(:from AS TIMESTAMP) AT TIME ZONE :zone
          AND o.created_at < CAST(CAST(:to AS DATE) + 1 AS TIMESTAMP) AT TIME ZONE :zone
        """;

private static final String SOLD =
        PLACED + " AND o.status NOT IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'CANCELLED', 'RETURNED')\n";
```

The date filter includes the first day and stops at the start of the day after the last. Sold excludes pending, cancelled and fully returned orders. Interest combines cart activity and distinct orders.

[JdbcSalesReport.java · L27–36](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcSalesReport.java#L27-L36)

```java
private static final String INTEREST = """

        FROM (
            SELECT product_id, times AS carted, 0 AS bought FROM cart_additions
            WHERE seller_keycloak_sub = :sub AND day BETWEEN :from AND :to
            UNION ALL
            SELECT i.product_id, 0, count(DISTINCT o.id)
            FROM orders o JOIN order_items i ON i.order_id = o.id
            WHERE\s""" + SOLD + """
            GROUP BY i.product_id
```

## Failure and limits

Shipped orders can count before settlement. A cart addition is an expression of interest even if later removed. Avoid using this chart as a ledger.

## How to check

Compare sellersSeeWhatTheySoldPerDay in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java) with the completion event. Look for a shipped order inside the range.

Related · [What if a member cannot afford automatic renewal?](renewal.md)

---

Previous · [How can two simultaneous invoices get distinct numbers?](tax-invoices.md) · Next · [Why does upgrading cost less than a full term?](membership.md)
