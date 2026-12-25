# Which points pay for a purchase first?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A customer has rewards expiring on two dates. The order service spends earlier lots first and checks the balance at placement.

```mermaid
flowchart TD
    A["Quote capped reward"] --> B["Lock expiring lots"]
    B --> C["Spend or reject stale balance"]
```

## How it works

[JdbcPointsRepository.java · L80–92](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcPointsRepository.java#L80-L92)

```java
public boolean take(UUID checkoutId, String customerKeycloakSub, int points, Instant now) {
    // Always in the same order, so two checkouts of a customer cannot deadlock
    List<Lot> lots = jdbcClient
            .sql("SELECT id, remaining, expires_at" + USABLE + "ORDER BY expires_at, id FOR UPDATE")
            .param("sub", customerKeycloakSub)
            .param("now", JdbcTimestamps.toUtc(now))
            .query((rs, rowNum) -> new Lot(
                    rs.getObject("id", UUID.class),
                    rs.getInt("remaining"),
                    JdbcTimestamps.instant(rs, "expires_at")))
            .list();
    int missing = points;
    Instant lastExpiry = now;
```

The locked lot query orders eligible balances. If taking the quoted amount fails, placement cannot keep the discount. A point offsets one baht up to half of products after coupons.

[LoyaltyPoints.java · L49–57](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/LoyaltyPoints.java#L49-L57)

```java
void take(Checkout checkout) {
    int used = checkout.pointsDiscount().intValueExact();
    if (used > 0 && !points.take(checkout.id(), checkout.customerKeycloakSub(), used, checkout.createdAt())) {
        throw new BusinessConflictException(
                "points-changed", "There are fewer points left; please review the cart");
    }
}

/** All points that a cancelled order used. */
```

## Failure and limits

Completion earns one point per 100 baht of qualifying retained goods. New lots last 365 days and restored points have at least 30 days. A preview does not pin the balance.

## How to check

Read pointsAreEarnedOnReceipt and the seller earnings case in [CouponIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java). Compare a payment with and without points.

Related · [Why does a successful submission still say pending?](saga.md)

---

Previous · [Why can a buyer lose a sale even with stock left?](flash-sales.md) · Next · [What if the confirmation response is lost?](idempotency.md)
