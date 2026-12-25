# Why can a buyer lose a sale even with stock left?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A flash sale can limit promotional units independently of physical stock. A customer and the whole shop can each have a ceiling.

```mermaid
flowchart TD
    A["Sale quantities"] --> B["Check shared and buyer caps"]
    B --> C["Claim before stock decision"]
```

## How it works

[SaleClaims.java · L65–76](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/SaleClaims.java#L65-L76)

```java
SaleLimit limit = wanted.limit();
Quota quota = claims.claim(wanted.orderId(), wanted.productId(), limit.startsAt(), wanted.quantity());
if (limit.quantity() != null && quota.claimed() > limit.quantity()) {
    throw new BusinessConflictException("sale-sold-out", "Fewer units are left at the sale price");
}
if (limit.perCustomer() != null
        && limit.perCustomer()
                < claims.countOf(checkout.customerKeycloakSub(), wanted.productId(), limit.startsAt())) {
    throw new BusinessConflictException(
            "sale-customer-limit", "One customer gets %d units at most".formatted(limit.perCustomer()));
}
publish(quota, checkout.createdAt());
```

Placement checks both caps. The release query marks claims as released and groups the relevant quantities for quota correction when orders cancel.

[JdbcSaleClaimRepository.java · L74–83](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcSaleClaimRepository.java#L74-L83)

```java
        WITH released AS (
            UPDATE sale_claims SET released_at = :now
            WHERE order_id IN (:orderIds) AND released_at IS NULL
            RETURNING product_id, sale_starts_at, quantity
        )
        SELECT product_id, sale_starts_at, sum(quantity) AS quantity FROM released
        GROUP BY product_id, sale_starts_at
        ORDER BY CAST(product_id AS TEXT)
        """)
.param("now", JdbcTimestamps.toUtc(now))
```

## Failure and limits

A delayed catalog count can make the offer look available. The order database decides the quota and inventory independently decides physical availability.

## How to check

Read aLimitedSaleIsNeverOversold and oneCustomerGetsOnlySoManyUnitsOfASale in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare the product and buyer constraints.

Related · [Why does preview offer a different coupon?](coupons.md)

---

Previous · [Who gets the last coupon use?](coupon-limits.md) · Next · [Which points pay for a purchase first?](points.md)
