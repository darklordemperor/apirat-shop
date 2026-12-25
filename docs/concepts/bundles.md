# Can the same units earn two bundle discounts?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A shop offers a set discount and a quantity discount on overlapping products. The algorithm selects the largest saving available at each step.

```mermaid
flowchart TD
    A["Eligible bundles"] --> B["Choose largest current saving"]
    B --> C["Exclude covered units"]
```

## How it works

[Bundle.java · L49–60](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/Bundle.java#L49-L60)

```java
Bundle best = null;
Map<UUID, BigDecimal> bestDiscounts = Map.of();
for (Bundle bundle : bundles) {
    Map<UUID, BigDecimal> discounts = bundle.discounts(left);
    if (sum(discounts).compareTo(sum(bestDiscounts)) > 0) {
        best = bundle;
        bestDiscounts = discounts;
    }
}
if (best == null) {
    break;
}
```

It compares candidate savings, records discounts and removes covered units from subsequent consideration. The lowered line prices feed shipping eligibility, coupons and seller earnings.

[Bundle.java · L62–76](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/Bundle.java#L62-L76)

```java
        BigDecimal discount = bestDiscounts.get(line.variant().variantId());
        if (discount != null) {
            shares.put(
                    line.variant().variantId(), new PricedLine.BundleShare(best.id(), best.name(), discount));
        }
        if (best.covers(line)) {
            taken.add(line.variant().productId());
        }
    }
}
return lines.stream()
        .map(line -> new PricedLine(
                line.variant(),
                line.quantity(),
                shares.get(line.variant().variantId())))
```

## Failure and limits

Greedy selection need not maximize every possible combination. A partial return uses the paid share instead of recalculating the original offer.

## How to check

Read [BundleTest](../../services/order-service/src/test/java/com/apirat/shop/order/domain/model/BundleTest.java) and the bundle scenario in [CouponIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java). Check the amount used for refunds as well as the price shown at checkout.

Related · [Could an address-book error create a second order?](address.md)

---

Previous · [Can the shop silently charge a higher price?](repricing.md) · Next · [Why does changing the carrier remove free shipping?](shipping.md)
