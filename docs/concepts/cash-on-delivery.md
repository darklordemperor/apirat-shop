# When is a purchase paid if the courier takes the money?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

With cash on delivery nothing is charged when the customer orders. The order is confirmed as soon as the stock is reserved, and each parcel is paid when it arrives.

```mermaid
flowchart TD
    A["Stock reserved"] --> B["Order confirmed, nothing paid"]
    B --> C["Seller ships the parcel"]
    C --> D{"Does the customer take it?"}
    D -->|yes| E["Cash collected for this order"]
    D -->|no| F["Seller gets it back, order cancelled"]
```

## How it works

A parcel that comes back costs the seller, so not everybody can choose this. The limits are in `app.checkout.cash`: ฿20,000 for the whole checkout, and fewer than two parcels that were not accepted in the last 90 days. Gifts are refused too, because the recipient would have to pay.

[CashPolicy.java · L19–22](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/CashPolicy.java#L19-L22)

```java
if (notAccepted >= maxNotAccepted) {
    return Refusal.PARCELS_NOT_ACCEPTED;
}
return total.compareTo(limit) > 0 ? Refusal.TOO_EXPENSIVE : null;
```

The checkout goes from `PENDING_STOCK` to `PAID` directly. In the database `PAID` therefore means "confirmed, ready to ship", and the website shows it that way when `cash_on_delivery` is set. See [the saga](saga.md).

The parcel counts as paid when the simulated courier delivers it, or earlier when the customer confirms, returns or exchanges it. Whatever comes first collects the money:

[OrderLifecycleUseCase.java · L215–217](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/OrderLifecycleUseCase.java#L215-L217)

```java
if (order.cash() != null && orders.collectCash(order.id(), now)) {
    outbox.append(CashCollectedEvent.TOPIC, "order", order.id().toString(), now, cashOf(order, now));
}
```

`collectCash` only updates an order without a `cash_collected_at`, so the event is sent once. Payment service then books it:

[CollectCashUseCase.java · L40–44](../../services/mock-payment-service/src/main/java/com/apirat/shop/payment/application/usecase/CollectCashUseCase.java#L40-L44)

```java
payments.insert(Payment.inCash(cash.checkoutId(), cash.customerKeycloakSub(), now), now);
Payment payment = payments.lockByCheckout(cash.checkoutId()).orElseThrow();
if (payments.insertCash(cash.orderId(), payment.id(), cash.amount(), cash.collectedAt())) {
    payments.updateStatus(payment.addCash(cash.amount()), now);
}
```

One checkout has one payment. It grows with each parcel, so a customer who takes only one of two parcels has paid for one.

## Failure and limits

- **The customer does not take the parcel.** The seller says so with `POST /api/v1/seller/orders/{id}/not-accepted`. The order is cancelled, the stock comes back, and nothing is refunded because nothing was paid.
- **A return overtakes the cash.** The two events have different topics, so payment service may hear about the return first. `OrderReturnedEvent` carries the cash with it, and the refund books it before it gives anything back.
- **Refunds** always go to the wallet: there is no card or account to send them to.
- The money is simulated. Nobody checks what a courier really collected, and a shop cannot refuse cash on delivery.

## How to check

`cashIsCollectedForEachParcelWhenItArrives` and `whoDoesNotAcceptParcelsPaysBeforeTheNextOne` in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java) follow the orders. `cashIsBookedOncePerParcelAlsoWhenTheReturnArrivesFirst` in [MockPaymentServiceIntegrationTest](../../services/mock-payment-service/src/test/java/com/apirat/shop/payment/MockPaymentServiceIntegrationTest.java) sends the events in the wrong order.

Related · [When does a seller receive earnings?](settlement.md)

---

Previous · [Can opening a shared checkout link spend money?](payment-page.md) · Next · [What does a simulated timeout mean?](mock-charge.md)
