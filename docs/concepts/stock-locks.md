# Can two customers both buy the last unit?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A cart can contain several variants across shops. Inventory needs enough of every requested line before holding any quantities.

```mermaid
flowchart TD
    A["Order variant locks"] --> B["Check every line"]
    B --> C["Reserve all or reject"]
```

## How it works

[JdbcStockRepository.java · L168–174](../../services/inventory-service/src/main/java/com/apirat/shop/inventory/infrastructure/persistence/JdbcStockRepository.java#L168-L174)

```java
public List<StockItem> lockAll(Collection<UUID> variantIds) {
    return jdbcClient
            .sql(SELECT + "WHERE variant_id IN (:ids) ORDER BY variant_id FOR UPDATE")
            .param("ids", variantIds)
            .query(this::mapRow)
            .list();
}
```

The query takes row locks in variant ID order. The use case checks every requested quantity and records one reservation decision per checkout before adjusting reserved stock.

[ReserveStockUseCase.java · L154–168](../../services/inventory-service/src/main/java/com/apirat/shop/inventory/application/usecase/ReserveStockUseCase.java#L154-L168)

```java
Map<UUID, StockItem> locked = stock.lockAll(wanted.keySet()).stream()
        .collect(Collectors.toMap(StockItem::variantId, Function.identity()));
boolean enough = wanted.entrySet().stream().allMatch(line -> {
    StockItem item = locked.get(line.getKey());
    return item != null && item.available() >= line.getValue();
});

ReservationStatus status = enough ? ReservationStatus.RESERVED : ReservationStatus.REJECTED;
if (!reservations.insert(id, status, wanted, now)) {
    return Optional.empty();
}
if (enough) {
    stock.adjust(wanted, 0, 1, now);
    announcer.announceChanges(locked.values());
    announcer.warnOfLowStock(locked.values(), wanted, now);
```

## Failure and limits

Common lock order reduces contention cycles. A missing variant rejects the group. Payment takes reserved stock and cancellation releases it. A later cancellation of a paid order uses separate restoration.

## How to check

Inspect concurrentCheckoutsNeverOversellOrDeadlock and reservationIsAllOrNothing in [InventoryServiceIntegrationTest](../../services/inventory-service/src/test/java/com/apirat/shop/inventory/InventoryServiceIntegrationTest.java). These cover tested interleavings only.

Related · [What if the confirmation response is lost?](idempotency.md)

---

Previous · [Why does a successful submission still say pending?](saga.md) · Next · [Why does reserving an item differ from moving it out of stock?](stock-history.md)
