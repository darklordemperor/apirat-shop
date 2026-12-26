# Does a delivered scan pay the seller?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A simulated carrier advances a parcel independently of the financial state. A delivered scan can notify the customer while the order is still shipped.

```mermaid
flowchart TD
    A["Due parcel"] --> B["Advance tracking"]
    B --> C["Notify without completing order"]
```

## How it works

[application.yml · L62–65](../../services/order-service/src/main/resources/application.yml#L62-L65)

```yaml
# The simulated carrier brings a parcel one step further after this time
parcel-step: ${PARCEL_STEP:1m}
parcel-poll-interval-ms: 5000
blocked-seller-poll-interval-ms: 5000
```

The job polls every five seconds for steps due at one-minute intervals by default. A successful final step selects normal delivery or return news.

[MoveParcelsUseCase.java · L57–72](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/MoveParcelsUseCase.java#L57-L72)

```java
boolean delivered = parcel.step() == ParcelStep.DELIVERED;
if (!parcels.reach(parcel, now, delivered ? null : now.plus(stepEvery))) {
    return false;
}
if (delivered) {
    Order order = orders.findById(parcel.orderId()).orElseThrow();
    if (parcel.returning()) {
        OrderNews.publish(outbox, order, Change.RETURN_DELIVERED, null, now);
    } else {
        lifecycle.collectCash(order, now);
        if (order.status() == OrderStatus.SHIPPED) { // Otherwise the customer already has it
            OrderNews.publish(outbox, order, Change.DELIVERED, null, now);
        }
    }
}
return true;
```

## Failure and limits

A customer may have confirmed already. The job checks SHIPPED before sending ordinary delivery news. Completion and settlement have their own transition.

## How to check

Read parcelsAreFollowedToTheCustomerAndBack in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare the parcel step with the order status after the last scan.

Related · [Why is a cancelled order still waiting for a refund?](refunds.md)

---

Previous · [When does a pre-order become overdue?](order-clocks.md) · Next · [What if the customer keeps half the order?](returns.md)
