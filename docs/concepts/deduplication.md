# Why does a repeated message usually change stock only once?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A consumer records the event ID in its own database. Another copy finds the same key and skips the business work.

```mermaid
flowchart TD
    A["Insert event marker"] --> B["New ID only"]
    B --> C["Apply state change"]
```

## How it works

[JdbcProcessedEvents.java · L18–27](../../service-support/src/main/java/com/apirat/shop/support/messaging/JdbcProcessedEvents.java#L18-L27)

```java
public boolean markProcessed(UUID eventId, String eventType, Instant processedAt) {
    return jdbcClient
                    .sql("""
                    INSERT INTO processed_events (event_id, event_type, processed_at)
                    VALUES (:eventId, :eventType, :processedAt)
                    ON CONFLICT (event_id) DO NOTHING
                    """)
                    .param("eventId", eventId)
                    .param("eventType", eventType)
                    .param("processedAt", JdbcTimestamps.toUtc(processedAt))
```

Insert on conflict returns whether this consumer recorded a new ID. The checkout handler wraps the marker and change together. Inventory uses the same pattern.

[CheckoutUseCase.java · L429–437](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/CheckoutUseCase.java#L429-L437)

```java
private void applyOnce(UUID eventId, String eventType, Consumer<Instant> change) {
    transactions.inTransaction(() -> {
        Instant now = Instant.now(clock);
        if (processedEvents.markProcessed(eventId, eventType, now)) {
            change.accept(now);
        }
        return null;
    });
}
```

## Failure and limits

The marker is scoped to the database and retention period. A different event ID for the same intent still needs a business condition such as an expected order state.

## How to check

Read redeliveredEventsAreAppliedOnce in [InventoryServiceIntegrationTest](../../services/inventory-service/src/test/java/com/apirat/shop/inventory/InventoryServiceIntegrationTest.java). Compare replay of one ID with a late event for a cancelled checkout.

Related · [Where does a repeatedly failing message go?](dead-letters.md)

---

Previous · [What if Kafka stops after an order is saved?](outbox.md) · Next · [How far back does duplicate protection reach?](retention.md)
