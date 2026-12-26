# What if the buyer cancels just as the seller ships?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

Both screens may show PAID. The database decides which transition wins by requiring the old state when updating the row.

```mermaid
flowchart TD
    A["Competing requests"] --> B["Conditional state update"]
    B --> C["Only winning transition publishes"]
```

## How it works

[JdbcOrderRepository.java · L203–228](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcOrderRepository.java#L203-L228)

```java
public boolean cancelPaid(UUID id, CancelReason reason, Instant now) {
    return cancel(id, reason, "status = 'PAID'", now);
}

@Override
public boolean cancelNotAccepted(UUID id, Instant now) {
    return cancel(
            id,
            CancelReason.NOT_ACCEPTED,
            "status = 'SHIPPED' AND cash_on_delivery AND cash_collected_at IS NULL",
            now);
}

private boolean cancel(UUID id, CancelReason reason, String condition, Instant now) {
    return jdbcClient
                    .sql("""
                    UPDATE orders
                    SET status = 'CANCELLED', cancel_reason = :reason,
                        refund_status = CASE WHEN cash_on_delivery THEN NULL ELSE 'PENDING' END,
                        status_changed_at = :now, updated_at = :now
                    WHERE id = :id AND\s""" + condition)
                    .param("reason", reason.name())
                    .param("now", JdbcTimestamps.toUtc(now))
                    .param("id", id)
                    .update()
            == 1;
```

Cancellation requires PAID. Shipping starts parcel tracking and queues news only after a successful change. A paid cancellation compensates the selected order independently.

[OrderLifecycleUseCase.java · L285–293](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/OrderLifecycleUseCase.java#L285-L293)

```java
private boolean ship(UUID orderId, Shipment shipment) {
    Instant now = Instant.now(clock);
    boolean shipped = orders.ship(orderId, shipment, now);
    if (shipped) {
        follow(orderId, shipment, now);
        log.info("Order {} is SHIPPED by {}", orderId, shipment.carrier());
        OrderNews.publish(outbox, orders.findById(orderId).orElseThrow(), Change.SHIPPED, null, now);
    }
    return shipped;
```

## Failure and limits

A stale action may get an order-status conflict. Reload before trying again. A shipped purchase follows the return process instead.

## How to check

Read shippingAndCancellingAtTheSameTimeHasOneWinner in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare the stored status with the events emitted by the winning action.

Related · [When does a pre-order become overdue?](order-clocks.md)

---

Previous · [How do two simultaneous purchases share one balance?](wallet.md) · Next · [Do I get my coupon back after cancelling one parcel?](compensation.md)
