# Who gets the last coupon use?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

Two buyers see the same offer. The database has to award the last use during placement because preview cannot hold it.

```mermaid
flowchart TD
    A["Competing placements"] --> B["Conditional coupon update"]
    B --> C["Commit eligible use"]
```

## How it works

[JdbcCouponRepository.java · L198–212](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcCouponRepository.java#L198-L212)

```java
UUID couponId = applied.coupon().id();
boolean taken = jdbcClient
                .sql("""
                UPDATE coupons SET used_count = used_count + 1, updated_at = :now
                WHERE id = :id AND active AND expires_at > :now AND used_count < usage_limit
                  AND (starts_at IS NULL OR starts_at <= :now)
                """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", couponId)
                .update()
        == 1;
// The update above locked the coupon, so another checkout of this customer is either counted here or waits
return taken
        && jdbcClient
                        .sql("""
```

The conditional update checks time, activity and remaining uses. The row lock also serializes later customer checks. Redemption belongs to the transaction with checkout and points.

[CheckoutUseCase.java · L229–238](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L229-L238)

```java
boolean inserted = transactions.inTransaction(() -> {
    boolean stored = checkouts.insert(checkout, idempotencyKey, fingerprint);
    if (stored) {
        saleClaims.take(checkout, shops);
        pricing.redeem(checkout, choice);
        points.take(checkout);
        publish(checkout, checkout.createdAt());
    }
    return stored;
});
```

## Failure and limits

A failed redemption rolls back local placement. Returning a use requires the checkout cancellation conditions and an unexpired coupon. A partial return does not release it.

## How to check

Read usageLimitHoldsForConcurrentCheckouts and memberQuotaHoldsForConcurrentCheckouts in [CouponIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java). Compare global and monthly limits.

Related · [Why can one shop send two orders?](preorders.md)

---

Previous · [Why does preview offer a different coupon?](coupons.md) · Next · [Why can a buyer lose a sale even with stock left?](flash-sales.md)
