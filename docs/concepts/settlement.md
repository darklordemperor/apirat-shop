# When does a seller receive earnings?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

The platform waits for completion so a return can be decided before paying the shop. Customer points and seller earnings are calculated separately.

```mermaid
flowchart TD
    A["Completed order"] --> B["Compute commission"]
    B --> C["Credit seller by event"]
```

## How it works

[OrderLifecycleUseCase.java · L304–315](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/OrderLifecycleUseCase.java#L304-L315)

```java
collectCash(order, now);
points.earn(order, now);
OrderNews.publish(outbox, order, Change.COMPLETED, reason, now);
Earnings earned = earnings.ofOrder(orderId, commissionRate);
outbox.append(
        OrderCompletedEvent.TOPIC,
        "order",
        orderId.toString(),
        now,
        new OrderCompletedEvent(
                orderId, order.sellerKeycloakSub(), earned.sellerAmount(), earned.commission(), now));
return true;
```

With [cash on delivery](cash-on-delivery.md), an order that completes counts as paid at the latest now. The order service calculates earnings and publishes the amount and commission. The default rate is five percent on eligible products after shop-funded discounts, with shipping added separately.

[application.yml · L54–61](../../services/order-service/src/main/resources/application.yml#L54-L61)

```yaml
order:
  ship-within: 7d
  complete-after: 7d
  answer-return-within: 7d
  exchange-within: 14d
  # Share of the product price that the platform keeps
  commission-rate: 0.05
  timeout-poll-interval-ms: 60000
```

## Failure and limits

Platform coupons and points do not lower seller earnings. The seller wallet may lag completion until the payment consumer handles the event.

## How to check

Compare sellersBearTheDiscount and the points case in [CouponIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java) with sellersAreCreditedOnce in [WalletIntegrationTest](../../services/mock-payment-service/src/test/java/com/apirat/shop/payment/WalletIntegrationTest.java). Check both calculation and duplicate handling.

Related · [How do two simultaneous purchases share one balance?](wallet.md)

---

Previous · [Why is a cancelled order still waiting for a refund?](refunds.md) · Next · [How can two simultaneous invoices get distinct numbers?](tax-invoices.md)
