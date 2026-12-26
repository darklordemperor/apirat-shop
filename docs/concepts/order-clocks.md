# When does a pre-order become overdue?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A seller needs time to send goods after they become available. The dispatch clock starts at the later of payment and the promised day in Bangkok.

```mermaid
flowchart TD
    A["Order status"] --> B["Choose relevant start instant"]
    B --> C["Apply corresponding deadline"]
```

## How it works

[OrderDeadlines.java · L18–25](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/OrderDeadlines.java#L18-L25)

```java
public Instant of(Order order) {
    return switch (order.status()) {
        case PAID -> canShipFrom(order).plus(shipWithin);
        case SHIPPED -> order.statusChangedAt().plus(completeAfter);
        case RETURN_REQUESTED, EXCHANGE_REQUESTED -> order.statusChangedAt().plus(answerReturnWithin);
        case EXCHANGE_ACCEPTED -> order.statusChangedAt().plus(exchangeWithin);
        case PENDING_STOCK, PENDING_PAYMENT, RETURN_DISPUTED, RETURNED, COMPLETED, CANCELLED -> null;
    };
```

PAID uses the shipping allowance. SHIPPED starts the confirmation period. RETURN_REQUESTED starts the seller response period. Each defaults to seven days.

[OrderDeadlines.java · L29–34](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/OrderDeadlines.java#L29-L34)

```java
private static Instant canShipFrom(Order order) {
    LocalDate shipsOn = order.delivery() == null ? null : order.delivery().shipsOn();
    Instant begins =
            shipsOn == null ? Instant.MIN : shipsOn.atStartOfDay(ZONE).toInstant();
    return begins.isAfter(order.statusChangedAt()) ? begins : order.statusChangedAt();
}
```

## Failure and limits

Overdue paid orders cancel, unconfirmed shipments complete and unanswered returns are accepted. A dispute has no deadline here and needs a decision.

## How to check

Read the three durations in order-service application.yml and the pre-order test in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare midnight in Bangkok with the payment instant.

Related · [What if the buyer cancels just as the seller ships?](shipment-race.md)

---

Previous · [Do I get my coupon back after cancelling one parcel?](compensation.md) · Next · [Does a delivered scan pay the seller?](parcels.md)
