# Why can a paid buyer still be unable to review?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A buyer has paid but has yet to confirm delivery. Catalog waits for completion evidence before accepting a review.

```mermaid
flowchart TD
    A["Completed order"] --> B["Catalog purchase record"]
    B --> C["Review eligibility"]
```

## How it works

[ReviewProductUseCase.java · L57–74](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ReviewProductUseCase.java#L57-L74)

```java
public void onOrderChanged(UUID eventId, OrderChangedEvent event) {
    if (event.change() != Change.COMPLETED) {
        return;
    }
    transactions.inTransaction(() -> {
        if (processedEvents.markProcessed(eventId, OrderChangedEvent.TOPIC, Instant.now(clock))) {
            // Always in the same order, so that two orders with the same products do not wait for each other
            event.items().stream()
                    .map(OrderChangedEvent.Item::productId)
                    .distinct()
                    .sorted()
                    .forEach(id -> reviews.addPurchase(
                            event.customerKeycloakSub(),
                            id,
                            event.changedAt(),
                            event.changedAt().plus(RemindOfReviewsUseCase.AFTER)));
        }
        return null;
```

The consumer ignores other changes and records purchase evidence once. The review check also excludes the shop owner. Product changes take a lock.

[ReviewProductUseCase.java · L193–201](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ReviewProductUseCase.java#L193-L201)

```java
private boolean mayReview(String customerKeycloakSub, ProductDetail product) {
    return !product.shop().ownerKeycloakSub().equals(customerKeycloakSub)
            && reviews.hasPurchased(customerKeycloakSub, product.product().id());
}

private void change(UUID productId, Runnable change) {
    transactions.inTransaction(() -> {
        reviews.lockProduct(productId);
        change.run();
```

## Failure and limits

The review page can open before the purchase event arrives. Check completion and delivery lag before assuming the buyer lost permission.

## How to check

Trace the COMPLETED branch and mayReview. Compare an owner with a different customer who has a recorded purchase.

Related · [Can one bad CSV product stop a whole upload?](catalog-import.md)

---

Previous · [Where do uploaded pictures live?](picture-storage.md) · Next · [Who sees a question before the shop answers?](questions.md)
