# What if the customer keeps half the order?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A customer requests a return before confirming receipt. The seller can accept or refuse. A refusal leaves an administrator to decide a dispute.

```mermaid
flowchart TD
    A["Accepted return"] --> B["Refund returned share"]
    B --> C["Complete any retained part"]
```

## How it works

[ReturnOrderUseCase.java · L199–219](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/ReturnOrderUseCase.java#L199-L219)

```java
private boolean accept(UUID orderId, OrderStatus from, Reason reason) {
    Instant now = Instant.now(clock);
    if (!returns.accept(orderId, from, now)) {
        return false;
    }
    log.info("Order {} is RETURNED", orderId);
    Order order = orders.findById(orderId).orElseThrow();
    points.giveBack(order, order.returnRequest().pointsBack(), now);
    OrderNews.publish(outbox, order, Change.RETURNED, reason, now);
    outbox.append(
            OrderReturnedEvent.TOPIC,
            "order",
            orderId.toString(),
            now,
            new OrderReturnedEvent(
                    orderId,
                    order.checkoutId(),
                    order.returnRequest().refundAmount(),
                    RefundOutcome.valueOf(order.returnRequest().simulatedRefundOutcome()),
                    order.returnRequest().refundToWallet(),
                    now));
```

Acceptance restores applicable points and queues the refund. Returning only some units completes the rest. Separate restocking checks the quantities that can be sold again.

[ReturnOrderUseCase.java · L125–138](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/ReturnOrderUseCase.java#L125-L138)

```java
public Order restock(String sellerKeycloakSub, UUID orderId, Map<UUID, Integer> quantities) {
    Order order = lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
    if (!order.returnAccepted()) {
        throw new BusinessConflictException("order-status-changed", "Nothing of this order was returned");
    }
    Map<UUID, Integer> returned = order.returnRequest().items().stream()
            .collect(Collectors.toMap(ReturnItem::variantId, ReturnItem::quantity));
    if (quantities.isEmpty()
            || quantities.entrySet().stream()
                    .anyMatch(entry ->
                            entry.getValue() < 1 || entry.getValue() > returned.getOrDefault(entry.getKey(), 0))) {
        throw new BusinessConflictException("return-items-invalid", "These units were not returned");
    }
    return lifecycle.change(orderId, current -> false, () -> {
```

## Failure and limits

A full accepted return includes shipping. A partial return refunds the discounted share without shipping. Accepting a return alone does not make stock available.

## How to check

Read someUnitsAreReturnedAndTheRestIsEarned and anAdminDecidesAboutAReturn in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare full and partial final states.

Related · [When does a seller receive earnings?](settlement.md)

---

Previous · [Does a delivered scan pay the seller?](parcels.md) · Next · [Why is a cancelled order still waiting for a refund?](refunds.md)
