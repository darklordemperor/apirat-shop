# Do I get my coupon back after cancelling one parcel?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A buyer pays once for two shops and cancels one order. Compensation reverses eligible effects, with different conditions for order-level and checkout-level benefits.

```mermaid
flowchart TD
    A["Cancel paid order"] --> B["Check siblings and expiry"]
    B --> C["Restore eligible shared uses"]
```

## How it works

[OrderLifecycleUseCase.java · L270–289](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/OrderLifecycleUseCase.java#L270-L289)

```java
if (!orders.cancelPaid(orderId, reason, now)) {
    return false;
}
log.info("Order {} is CANCELLED: {}", orderId, reason);
Order order = orders.findById(orderId).orElseThrow();
saleClaims.giveBack(List.of(orderId), now);
coupons.returnUses(order.checkoutId(), now);
points.giveBack(order, now);
OrderNews.publish(
        outbox,
        order,
        Change.CANCELLED,
        reason == CancelReason.CUSTOMER_CANCELLED ? null : Reason.valueOf(reason.name()),
        now);
outbox.append(
        OrderCancelledEvent.TOPIC,
        "order",
        orderId.toString(),
        now,
        new OrderCancelledEvent(
```

After a successful paid cancellation, the use case returns sale claims and points and queues cancellation news. The coupon repository locks the checkout and checks all sibling orders.

[JdbcCouponRepository.java · L236–251](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcCouponRepository.java#L236-L251)

```java
public void returnUses(UUID checkoutId, Instant now) {
    // When the last two orders are cancelled at the same time, the second one waits here and then sees both
    jdbcClient
            .sql("SELECT id FROM checkouts WHERE id = :id FOR UPDATE")
            .param("id", checkoutId)
            .query(UUID.class)
            .single();
    // Quota first, then by coupon id: the order in which checkouts take them, so the two can never deadlock
    List<UUID> returnable = jdbcClient
            .sql("""
                    SELECT c.id
                    FROM checkout_coupons used JOIN coupons c ON c.id = used.coupon_id
                    WHERE used.checkout_id = :id AND used.returned_at IS NULL AND c.expires_at > :now
                      AND NOT EXISTS (
                          SELECT 1 FROM orders WHERE checkout_id = :id AND status <> 'CANCELLED')
                    ORDER BY c.id
```

## Failure and limits

An active sibling prevents coupon restoration. Expired and already returned uses are excluded. Refund and stock messages can still be in flight after the local commit.

## How to check

Read lastTwoOrdersCancelledAtTheSameTime in [CouponIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java). Check how locking the parent lets the second cancellation see both results.

Related · [How do two simultaneous purchases share one balance?](wallet.md)

---

Previous · [What if the buyer cancels just as the seller ships?](shipment-race.md) · Next · [When does a pre-order become overdue?](order-clocks.md)
