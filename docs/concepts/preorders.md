# Why can one shop send two orders?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A buyer wants available goods now and a future item later. Splitting a mixed shop creates separate delivery groups within one payment.

```mermaid
flowchart TD
    A["Mixed shop"] --> B["Buyer elects split"]
    B --> C["Two order totals in one checkout"]
```

## How it works

[ShopLines.java · L70–85](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/ShopLines.java#L70-L85)

```java
public boolean canSendApart() {
    return shipsOn() != null
            && lines.stream().anyMatch(line -> line.variant().preorderShipsOn() == null);
}

/** Each becomes an order: it has its own fee, and only its own products count for free shipping. */
public List<ShopLines> parcels() {
    if (!apart || !canSendApart()) {
        return List.of(this);
    }
    Map<Boolean, List<PricedLine>> later = lines.stream()
            .collect(Collectors.partitioningBy(line -> line.variant().preorderShipsOn() != null));
    return Stream.of(false, true)
            .map(preorder -> new ShopLines(shopId, later.get(preorder), zone, shipping, false))
            .toList();
}
```

Only eligible mixed groups split. Quote distributes product and shipping discounts by their respective amounts. The later part takes the difference and whole points are capped to avoid overpaying it.

[Quote.java · L43–58](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/Quote.java#L43-L58)

```java
ShopLines now = parts.getFirst();
ShopLines later = parts.getLast();
BigDecimal product = share(productDiscount, now.subtotal(), lines.subtotal(), 2);
BigDecimal shipping = share(shippingDiscount, now.shippingFee(), lines.shippingFee(), 2);
BigDecimal laterPaid = later.subtotal().subtract(productDiscount.subtract(product));
// Points are whole, so rounding could give the later part more than it costs
BigDecimal laterPoints = pointsDiscount
        .subtract(share(pointsDiscount, now.subtotal().subtract(product), productsWithCoupon(), 0))
        .min(laterPaid.setScale(0, RoundingMode.DOWN));
return List.of(
        new ShopQuote(now, product, shipping, pointsDiscount.subtract(laterPoints)),
        new ShopQuote(
                later,
                productDiscount.subtract(product),
                shippingDiscount.subtract(shipping),
                laterPoints));
```

## Failure and limits

Each parcel gets its own fee. Without splitting the latest dispatch day controls the shipment. A later edit to the catalog does not reprice a saved order.

## How to check

Check [ParcelsTest](../../services/order-service/src/test/java/com/apirat/shop/order/domain/model/ParcelsTest.java) and aShopSendsWhatItHasFirst in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Sum both shares and compare them with the original quote.

Related · [Who gets the last coupon use?](coupon-limits.md)

---

Previous · [Why does changing the carrier remove free shipping?](shipping.md) · Next · [Why does preview offer a different coupon?](coupons.md)
