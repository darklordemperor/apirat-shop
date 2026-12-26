# Why does upgrading cost less than a full term?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A member moves to a higher tier partway through the billing period. The new offer charges for remaining time while preserving the end date.

```mermaid
flowchart TD
    A["Current membership"] --> B["Prorate same-period upgrade"]
    B --> C["Apply after payment"]
```

## How it works

[Subscription.java · L36–54](../../services/user-service/src/main/java/com/apirat/shop/user/domain/model/Subscription.java#L36-L54)

```java
public Optional<Offer> offer(SubscriptionPlan plan, BillingPeriod period, Instant now, ZoneId zone) {
    Optional<SubscriptionTerm> current = current(now);
    BigDecimal fullPrice = plan.price(period);
    if (current.isPresent() && plan.tier().compareTo(current.get().tier()) > 0) {
        SubscriptionTerm term = current.get();
        return term.period() != period
                ? Optional.empty()
                : Optional.of(new Offer(
                        PurchaseKind.UPGRADE,
                        plan.tier(),
                        period,
                        term.upgradePrice(fullPrice, now),
                        fullPrice,
                        now,
                        term.endsAt()));
    }
    if (next(now).isPresent()) {
        return Optional.empty();
    }
```

An immediate upgrade requires the same billing period. The calculation multiplies the nonnegative price difference by the fraction of time left and rounds half up. Lower tiers start next term.

[SubscriptionTerm.java · L50–58](../../services/user-service/src/main/java/com/apirat/shop/user/domain/model/SubscriptionTerm.java#L50-L58)

```java
public BigDecimal upgradePrice(BigDecimal newFullPrice, Instant now) {
    BigDecimal left = BigDecimal.valueOf(Duration.between(now, endsAt).toMillis());
    BigDecimal whole = BigDecimal.valueOf(Duration.between(startsAt, endsAt).toMillis());
    return newFullPrice
            .subtract(fullPrice)
            .max(BigDecimal.ZERO)
            .multiply(left)
            .divide(whole, MONEY_SCALE, RoundingMode.HALF_UP);
}
```

## Failure and limits

An existing next term can prevent another booking. A price offer alone does not activate a paid membership. Coupon quotas are separate monthly checks.

## How to check

Compare [SubscriptionTest](../../services/user-service/src/test/java/com/apirat/shop/user/domain/model/SubscriptionTest.java) with [SubscriptionIntegrationTest](../../services/user-service/src/test/java/com/apirat/shop/user/SubscriptionIntegrationTest.java). Check the immediate start, unchanged end and an attempted period switch.

Related · [How can two simultaneous invoices get distinct numbers?](tax-invoices.md)

---

Previous · [Why does the sales dashboard differ from wallet deposits?](sales.md) · Next · [What if a member cannot afford automatic renewal?](renewal.md)
