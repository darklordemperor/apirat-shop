# When does an unfinished purchase disappear?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A customer closes the page. Scheduled work continues without the browser and handles a missing stock answer separately from missed payment.

```mermaid
flowchart TD
    A["Clock scan"] --> B["Check pending state"]
    B --> C["Cancel and restore when needed"]
```

## How it works

[application.yml · L44–48](../../services/order-service/src/main/resources/application.yml#L44-L48)

```yaml
checkout:
  payment-window: 15m
  # Longer than the Kafka retries of inventory-service, which give up after about a minute
  stock-window: 5m
  expiry-poll-interval-ms: 15000
```

The service checks every 15 seconds by default. Stock gets five minutes. Successful reservation starts a separate 15-minute payment window. Each expired item has its own transaction.

[CheckoutUseCase.java · L314–324](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L314-L324)

```java
public int cancelExpired() {
    Instant now = Instant.now(clock);
    List<UUID> unanswered = checkouts.findStockUndecided(now.minus(stockWindow), EXPIRY_BATCH_SIZE);
    // The goods leave the cart only once they are reserved, so there is nothing to restore
    unanswered.forEach(id -> transactions.inTransaction(
            () -> cancel(id, OrderStatus.PENDING_STOCK, CancelReason.STOCK_TIMEOUT, now)));
    List<UUID> expired = checkouts.findPaymentExpired(now, EXPIRY_BATCH_SIZE);
    expired.forEach(id -> transactions.inTransaction(() -> {
        cancelAndRestoreCart(id, OrderStatus.PENDING_PAYMENT, CancelReason.PAYMENT_EXPIRED, now);
        return null;
    }));
```

## Failure and limits

A scan can occur after the nominal deadline. Stock timeout needs no cart repair. Payment expiry restores lines. Late decisions must match the expected prior state.

## How to check

Compare checkoutWithoutAStockAnswer and expiredCheckoutIsCancelledOnce in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Check the assertions after delayed events.

Related · [Can opening a shared checkout link spend money?](payment-page.md)

---

Previous · [What does a simulated timeout mean?](mock-charge.md) · Next · [How do two simultaneous purchases share one balance?](wallet.md)
