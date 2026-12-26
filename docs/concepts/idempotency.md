# What if the confirmation response is lost?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A buyer retries the same purchase after a network interruption. Idempotency means the same attempt can recover its existing checkout.

```mermaid
flowchart TD
    A["Same request and key"] --> B["Compare stored fingerprint"]
    B --> C["Return prior checkout or conflict"]
```

## How it works

[confirm-order.page.ts · L365–372](../../frontend/src/app/features/cart/confirm-order.page.ts#L365-L372)

```typescript
const serialized = JSON.stringify(request);
if (this.attempt.request !== serialized) {
  this.attempt = { request: serialized, key: crypto.randomUUID() };
}
this.busy.set(true);
this.error.set('');
try {
  const placed = await this.api.placeCheckout(request, this.attempt.key);
```

The form associates a random key with serialized input. Order service looks up the customer and key, then compares the request fingerprint. Concurrent losing inserts read the winner.

[CheckoutUseCase.java · L403–409](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L403-L409)

```java
private Checkout replay(PlacedRequest placed, String fingerprint) {
    if (!placed.requestFingerprint().equals(fingerprint)) {
        throw new BusinessConflictException(
                "key-reused", "Idempotency-Key was already used for a different request");
    }
    return checkouts.findById(placed.checkoutId()).orElseThrow();
}
```

## Failure and limits

Different input under the same key produces key-reused. Reloading the form can lose the in-memory key. Check existing orders before making a fresh attempt.

## How to check

Inspect sameIdempotencyKeyPlacesOneCheckoutEvenConcurrently in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java) and the losing insert branch in place. Expect one checkout ID.

Related · [Can two customers both buy the last unit?](stock-locks.md)

---

Previous · [Which points pay for a purchase first?](points.md) · Next · [Why does a successful submission still say pending?](saga.md)
