# Why does a successful submission still say pending?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A checkout is a sequence of local commits called a saga. The order database records the request before inventory decides whether it can be filled.

```mermaid
stateDiagram-v2
    [*] --> PENDING_STOCK: customer places the checkout
    PENDING_STOCK --> PENDING_PAYMENT: stock reserved
    PENDING_STOCK --> PAID: stock reserved, paid on delivery
    PENDING_STOCK --> CANCELLED: sold out, no answer or customer cancels
    PENDING_PAYMENT --> PAID: charge succeeded
    PENDING_PAYMENT --> CANCELLED: declined, expired, seller blocked or customer cancels
```

## Choreography or orchestration?

Both, for different halves of the job. **Decisions are orchestrated**: only order service moves the checkout from one state to the next. **Work is choreographed**: order service announces the new state, and inventory and payment each choose what to do about it.

| Question | Pure choreography | Pure orchestration | This code |
| --- | --- | --- | --- |
| Who knows the whole sequence? | Nobody | The orchestrator | Order service, in `CheckoutUseCase` |
| What is sent? | Events: "this happened" | Commands: "do this" | Events: `order.checkout-status-changed.v1` |
| Who picks the work for a step? | Each participant | The orchestrator | Each participant, by the status in the event |
| Do participants listen to each other? | Yes | No | No. Inventory and payment listen to order service, never to each other |
| Who handles a missing answer? | Each participant | The orchestrator | Order service, in `cancelExpired` |
| Who decides to compensate? | Each participant | The orchestrator | Order service. Each participant knows how to undo its own part |

There is no saga framework. The state is the `status` column of `checkouts`.

## How it works

### Orchestrated: one method changes the state

[CheckoutUseCase.java · L387–399](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L387-L399)

```java
private Optional<Checkout> transition(UUID checkoutId, OrderStatus from, Transition to, Instant now) {
    if (!checkouts.transition(checkoutId, from, to, now)) {
        return Optional.empty();
    }
    Checkout changed = checkouts.findById(checkoutId).orElseThrow();
    if (to.status() == OrderStatus.CANCELLED) {
        saleClaims.giveBack(changed.orders().stream().map(Order::id).toList(), now);
        coupons.returnUses(checkoutId, now);
        changed.orders().forEach(order -> points.giveBack(order, now));
    }
    publish(changed, now);
    return Optional.of(changed);
}
```

Every change after placement passes through here. The update only matches a checkout that is still in the state `from`, so a late or repeated answer changes nothing. The new state and its event are saved in one transaction through the [outbox](outbox.md).

### Orchestrated: answers come back to order service

[CheckoutUseCase.java · L301–328](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L301-L328)

```java
public void onStockDecided(UUID eventId, StockReservationDecidedEvent event) {
    applyOnce(eventId, StockReservationDecidedEvent.TOPIC, now -> {
        if (!event.reserved()) {
            cancel(event.checkoutId(), OrderStatus.PENDING_STOCK, CancelReason.OUT_OF_STOCK, now);
            return;
        }
        boolean cash = checkouts
                .findById(event.checkoutId())
                .filter(Checkout::cashOnDelivery)
                .isPresent();
        transition(
                        event.checkoutId(),
                        OrderStatus.PENDING_STOCK,
                        cash ? Transition.paid() : Transition.awaitPayment(now.plus(paymentWindow)),
                        now)
                .ifPresent(checkout -> {
                    carts.remove(
                            checkout.customerKeycloakSub(),
                            checkout.lines().stream()
                                    .map(CartLine::variantId)
                                    .toList());
                    if (cash) {
                        checkout.orders()
                                .forEach(order -> OrderNews.publish(outbox, order, Change.CONFIRMED, null, now));
                    }
                });
    });
}
```

Inventory only says whether it reserved the goods. That this opens the payment, or confirms an order that is [paid on delivery](cash-on-delivery.md), is decided here. `onPaymentDecided` does the same with the answer of payment service.

### Choreographed: each participant chooses its work

Both services read the same event. Inventory reacts to three of the four states:

[ReserveStockUseCase.java · L63–70](../../services/inventory-service/src/main/java/com/apirat/shop/inventory/application/usecase/ReserveStockUseCase.java#L63-L70)

```java
switch (event.status()) {
    case PENDING_STOCK -> reserve(event, now);
    case PENDING_PAYMENT -> {
        // Stock stays reserved while the customer pays
    }
    case PAID -> take(event, now);
    case CANCELLED -> release(event.checkoutId(), now);
}
```

Payment reacts to two of them:

[ProcessPaymentUseCase.java · L51–64](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/ProcessPaymentUseCase.java#L51-L64)

```java
switch (event.status()) {
    case PENDING_PAYMENT ->
        payments.insert(
                Payment.open(
                        event.checkoutId(),
                        event.customerKeycloakSub(),
                        event.totalAmount(),
                        event.paymentExpiresAt()),
                now);
    case CANCELLED -> cancel(event.checkoutId(), now);
    case PENDING_STOCK, PAID -> {
        // Nothing to collect yet, or already collected
    }
}
```

Nothing in order service calls "reserve" or "refund". Its REST client for inventory only reads the available units, for the cart.

## The successful path

```mermaid
sequenceDiagram
    actor C as Customer
    participant O as Order service
    participant I as Inventory service
    participant P as Payment service
    C->>O: POST /api/v1/checkout
    Note over O: decides PENDING_STOCK
    O--)I: checkout is PENDING_STOCK
    Note over I: reserves all lines or none
    I--)O: reservation decided
    Note over O: decides PENDING_PAYMENT
    O--)P: checkout is PENDING_PAYMENT
    Note over P: opens the payment
    C->>P: POST /api/v1/payments/{checkoutId}/charge
    P--)O: payment decided
    Note over O: decides PAID
    O--)I: checkout is PAID
    Note over I: takes the reserved units
```

Solid arrows are HTTP, the others are Kafka. Each status event goes to both services; the diagram shows only the one that acts on it.

| Step | Who | Local transaction | Event |
| ---: | --- | --- | --- |
| 1 | Order | [Stores](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L243-L257) the checkout and its orders, takes sale units, coupons and points | `order.checkout-status-changed.v1` with `PENDING_STOCK` |
| 2 | Inventory | Reserves every line or none | `inventory.reservation-decided.v1` |
| 3 | Order | Starts the 15-minute payment window, removes the bought lines from the cart | Status `PENDING_PAYMENT` |
| 4 | Payment | Opens a payment for the amount in the event | None |
| 5 | Payment | The customer charges it, directly at payment service | `payment.decided.v1` |
| 6 | Order | Marks the checkout and its orders as paid | Status `PAID` |
| 7 | Inventory | Takes the reserved units out of stock | None |

## When a step fails

Order service decides on `CANCELLED` and publishes it once. The other two undo their own part when they read it.

| Cause | `cancelReason` | Cart | Inventory | Payment |
| --- | --- | --- | --- | --- |
| Not enough stock | `OUT_OF_STOCK` | Lines never left it | Holds nothing | None was opened |
| No answer about stock in 5 minutes | `STOCK_TIMEOUT` | Lines never left it | Releases, or remembers the cancellation | None was opened |
| Charge declined | `PAYMENT_FAILED` | Restored | Releases | Stays failed |
| Not paid in 15 minutes | `PAYMENT_EXPIRED` | Restored | Releases | Closed, or refunded |
| Customer cancels before paying | `CUSTOMER_CANCELLED` | Restored | Releases, or remembers the cancellation | Closed, or refunded |
| A seller is blocked while payment is open | `SELLER_BLOCKED` | Restored | Releases | Closed, or refunded |

- **Refunded** happens when a charge succeeded but its answer reached order service after the cancellation. Order service ignores the answer; payment service sees `CANCELLED` on a paid payment and pays it back.
- **Remembers the cancellation** happens when `CANCELLED` arrives without any reservation. Inventory stores a `RELEASED` one, so a delayed or replayed request for this checkout never holds stock.
- Sale units, points and coupons live in the order database. They go back in the transaction that cancels, not through an event. A coupon that has expired is not returned.

## After payment

Each order now moves on its own. Order service still decides to [cancel one](compensation.md) and publishes `order.order-cancelled.v1`. Inventory puts the units back and payment refunds the amount.

This part leans further towards choreography. The order is `CANCELLED` at once and waits for nobody. Payment service owns the [retries of a refund](refunds.md), and order service only records the result from `payment.refund-status-changed.v1`.

## Adding another service

- It only reacts, and nobody waits for it: listen to `order.checkout-status-changed.v1`. Order service does not change.
- The checkout has to wait for its answer: order service needs a new state, a listener for the answer, a deadline and a reason to cancel.

## Failure and limits

There is no transaction spanning all databases, so for a moment they disagree. Steps 4 and 7 send no answer: if inventory cannot take the units of a paid checkout, order service does not find out. The message is retried for about a minute and then waits as a [dead letter](dead-letters.md). The [nightly comparison](books.md) reports the difference but does not correct it.

## How to check

| Behaviour | Test |
| --- | --- |
| Steps in order, split per shop | multiShopCheckoutIsSplitPerShopAndPaid in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java) |
| Sold out keeps the cart, a declined charge restores it | outOfStockCancelsAndKeepsTheCart, failedPaymentCancelsAndRestoresTheCart |
| Late answers do not revive a checkout | checkoutWithoutAStockAnswerIsCancelledAndALateAnswerDoesNotReviveIt, expiredCheckoutIsCancelledOnceAndALatePaymentDoesNotReviveIt |
| A request after its cancellation reserves nothing | aRequestThatArrivesAfterTheCancellationReservesNothing in [InventoryServiceIntegrationTest](../../services/inventory-service/src/test/java/com/apirat/shop/inventory/InventoryServiceIntegrationTest.java) |
| A paid charge is refunded when the checkout was cancelled | cancelledCheckoutRefundsACompletedChargeAndClosesAnOpenOne in [MockPaymentServiceIntegrationTest](../../services/mock-payment-service/src/test/java/com/apirat/shop/payment/MockPaymentServiceIntegrationTest.java) |

Each of these covers one service and plays the part of the others. The successful path through all three runs in the browser test "a product goes from the seller to the customer" in [shopping.spec.ts](../../frontend/e2e/shopping.spec.ts#L143).

Related · [What if Kafka stops after an order is saved?](outbox.md)

---

Previous · [What if the confirmation response is lost?](idempotency.md) · Next · [Can two customers both buy the last unit?](stock-locks.md)
