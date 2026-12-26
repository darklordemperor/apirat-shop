# What if the customer keeps half the order?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A customer requests a return before confirming receipt. The seller can accept or refuse. A refusal leaves an administrator to decide a dispute.

```mermaid
flowchart TD
    A["Accepted return"] --> B["Refund returned share"]
    B --> C["Complete any retained part"]
```

## How it works

[ReturnOrderUseCase.java · L205–229](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/ReturnOrderUseCase.java#L205-L229)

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
                    order.cash() == null
                            ? null
                            : OrderLifecycleUseCase.cashOf(
                                    order, order.cash().collectedAt()),
                    now));
```

Acceptance restores applicable points and queues the refund. Returning only some units completes the rest. Separate restocking checks the quantities that can be sold again.

[ReturnOrderUseCase.java · L130–143](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/ReturnOrderUseCase.java#L130-L143)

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

### Another size instead of the money

The customer can also ask for another variant of the same product. It must cost the same, and all units of the bought variant are exchanged.

```mermaid
flowchart TD
    A["Customer asks"] --> B["Inventory reserves the new units"]
    B -->|"sold out"| C["Order is SHIPPED again"]
    B -->|"reserved"| D["Seller accepts within 7 days"]
    D --> E["Customer sends the old units back"]
    E --> F["Seller sends the new units within 14 days"]
    F --> G["Order is SHIPPED again"]
```

The order waits in `EXCHANGE_REQUESTED` and then `EXCHANGE_ACCEPTED`. `order.exchange-changed.v1` tells inventory to reserve, to let go or to take the units, and `inventory.exchange-stock-decided.v1` is its answer. A seller can accept only after the answer. When the seller refuses, or either time runs out, the reserved units go back and the customer can still ask for a refund. No money moves, so nothing has to be compensated in payment.

An order can be exchanged once. Only when the wanted variant was sold out may the customer try another one. See [ExchangeOrderUseCase](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/ExchangeOrderUseCase.java).

## Failure and limits

A full accepted return includes shipping. A partial return refunds the discounted share without shipping. Accepting a return alone does not make stock available.

## How to check

Read someUnitsAreReturnedAndTheRestIsEarned and anAdminDecidesAboutAReturn in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). Compare full and partial final states.

Related · [When does a seller receive earnings?](settlement.md)

---

Previous · [Does a delivered scan pay the seller?](parcels.md) · Next · [Why is a cancelled order still waiting for a refund?](refunds.md)
