# Can the shop silently charge a higher price?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Cart and pricing

A sale ends while the buyer confirms. The server fetches the selected variants again and compares its new grand total with the amount shown.

```mermaid
flowchart TD
    A["Reload live offers"] --> B["Compare expected total"]
    B --> C["Insert only on agreement"]
```

## How it works

[CheckoutPricing.java · L61–73](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutPricing.java#L61-L73)

```java
Map<UUID, VariantSnapshot> variants = catalog.findVariants(variantIds).stream()
        .filter(VariantSnapshot::sellable)
        .collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
if (variants.size() != selected.size()) {
    throw new BusinessConflictException("items-unavailable", "Some items are no longer available");
}
if (variants.values().stream().anyMatch(variant -> variant.shopOpensOn() != null)) {
    throw new BusinessConflictException(
            "shop-on-holiday", "A shop is closed for some days; please review the cart");
}
return selected.stream()
        .map(line -> new PricedLine(variants.get(line.variantId()), line.quantity()))
        .toList();
```

Unavailable variants and shop holidays stop the purchase. After discounts and points the server uses a decimal comparison before starting the insert transaction.

[CheckoutUseCase.java · L221–230](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L221-L230)

```java
Quote quote = Quote.of(shops, selection.applied())
        .withPoints(command.usePoints() ? points.balance(customerKeycloakSub, now) : 0);
Checkout checkout = Checkout.place(customerKeycloakSub, quote, command.shippingAddress(), command.gift(), now);
if (checkout.grandTotal().compareTo(command.expectedTotal()) != 0) {
    throw new BusinessConflictException(
            "price-changed", "Prices changed since the cart was loaded; please review the cart");
}

boolean inserted = transactions.inTransaction(() -> {
    boolean stored = checkouts.insert(checkout, idempotencyKey, fingerprint);
```

## Failure and limits

A changed price requires a fresh review. An unavailable catalog can produce 503 with no placement. Stock still needs a later decision even after a successful price check.

## How to check

Find refusesChangedPrices and answers503 in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Check that the total comparison precedes insert.

Related · [Why does changing the carrier remove free shipping?](shipping.md)

---

Previous · [Could an address-book error create a second order?](address.md) · Next · [Can the same units earn two bundle discounts?](bundles.md)
