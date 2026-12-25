# Why does changing the carrier remove free shipping?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A shop waives its standard shipping charge above a threshold. A different carrier or a second parcel can change that decision.

```mermaid
flowchart TD
    A["Group parcel weight"] --> B["Check default carrier and subtotal"]
    B --> C["Free or zone fee"]
```

## How it works

[ShopLines.java · L96–106](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/ShopLines.java#L96-L106)

```java
public BigDecimal shippingFee(ShippingOption option) {
    List<ShopLines> parcels = parcels();
    if (parcels.size() > 1) {
        return parcels.stream().map(parcel -> parcel.shippingFee(option)).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
    BigDecimal freeFrom = freeShippingFrom();
    boolean free = freeFrom != null
            && subtotal().compareTo(freeFrom) >= 0
            && option.equals(shippingOptions().getFirst());
    return free ? BigDecimal.ZERO.setScale(2) : option.feeFor(zone, weightGrams());
}
```

The first offered option qualifies when the parcel subtotal reaches the threshold. Otherwise the carrier receives the zone and the sum of grams times quantity. Bundles reduce this subtotal before coupons.

[ShopLines.java · L109–116](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/ShopLines.java#L109-L116)

```java
    return lines.getFirst().variant().shippingOptions();
}

public int weightGrams() {
    return lines.stream()
            .mapToInt(line -> line.variant().weightGrams() * line.quantity())
            .sum();
}
```

## Failure and limits

A carrier disappearing before confirmation causes a conflict. Recheck the choice and total. Splitting a shipment can leave each part below the threshold.

## How to check

Read [ShippingFeeTest](../../services/order-service/src/test/java/com/apirat/shop/order/domain/model/ShippingFeeTest.java) and the distance and weight scenario in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare the default carrier with the same goods on another option.

Related · [Can the same units earn two bundle discounts?](bundles.md)

---

Previous · [Can the same units earn two bundle discounts?](bundles.md) · Next · [Why can one shop send two orders?](preorders.md)
