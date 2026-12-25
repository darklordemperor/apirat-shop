# Why does reserving an item differ from moving it out of stock?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A shopper holds an item while paying. The seller needs to distinguish units physically on hand from the smaller number still available.

```mermaid
flowchart TD
    A["Hold units"] --> B["Commit physical movement"]
    B --> C["Record resulting count"]
```

## How it works

[ReserveStockUseCase.java · L105–118](../../services/inventory-service/src/main/java/com/apirat/shop/inventory/application/usecase/ReserveStockUseCase.java#L105-L118)

```java
ReservationStatus status = enough ? ReservationStatus.RESERVED : ReservationStatus.REJECTED;
if (!reservations.insert(event.checkoutId(), status, wanted, now)) {
    return;
}
if (enough) {
    stock.adjust(wanted, 0, 1, now);
    announcer.announceChanges(locked.values());
}
outbox.append(
        StockReservationDecidedEvent.TOPIC,
        "checkout",
        event.checkoutId().toString(),
        now,
        new StockReservationDecidedEvent(event.checkoutId(), enough, now));
```

Reservation adjusts the reserved count without taking physical units. A stock movement locks rows, adjusts counters and records the reason, delta and resulting on-hand amount.

[StockMover.java · L61–77](../../services/inventory-service/src/main/java/com/apirat/shop/inventory/application/usecase/StockMover.java#L61-L77)

```java
    List<StockItem> locked = stock.lockAll(units.keySet());
    stock.adjust(units, onHandSign, reservedSign, now);
    for (StockItem item : locked) {
        int change = onHandSign * units.get(item.variantId());
        history.add(
                new StockMovement(
                        item.variantId(),
                        reason,
                        change,
                        item.onHand() + change,
                        orders.get(item.variantId()),
                        null,
                        now),
                null);
    }
    announcer.announceChanges(locked);
}
```

## Failure and limits

Movement history begins with its migration. Reconstructing availability requires reservation state too. Check StockMismatched before changing quantities.

## How to check

Compare the signs passed by takeReserved with reservation and cancellation. Inspect [InventoryServiceIntegrationTest](../../services/inventory-service/src/test/java/com/apirat/shop/inventory/InventoryServiceIntegrationTest.java) for the paid and cancelled cases.

Related · [How can an admin find a missing refund or stock movement?](books.md)

---

Previous · [Can two customers both buy the last unit?](stock-locks.md) · Next · [Can opening a shared checkout link spend money?](payment-page.md)
