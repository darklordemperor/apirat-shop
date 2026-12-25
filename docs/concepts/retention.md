# How far back does duplicate protection reach?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

The shop keeps recent processing history longer than published messages. This gives operators time to investigate retries while limiting table growth.

```mermaid
flowchart TD
    A["Age threshold"] --> B["Skip locked rows"]
    B --> C["Delete eligible history"]
```

## How it works

[ServiceSupportConfiguration.java · L58–63](../../service-support/src/main/java/com/apirat/shop/support/ServiceSupportConfiguration.java#L58-L63)

```java
public EventHistoryCleanup eventHistoryCleanup(
        JdbcClient jdbcClient,
        Clock clock,
        @Value("${app.event-history.keep-published:7d}") Duration keepPublished,
        @Value("${app.event-history.keep-processed:30d}") Duration keepProcessed) {
    return new EventHistoryCleanup(jdbcClient, clock, keepPublished, keepProcessed);
```

Published rows default to seven days and processed markers to thirty. Cleanup begins after one minute, repeats hourly and skips locked rows in batches. The normal dead-letter replay window is fourteen days.

[EventHistoryCleanup.java · L34–48](../../service-support/src/main/java/com/apirat/shop/support/messaging/EventHistoryCleanup.java#L34-L48)

```java
@Scheduled(
        initialDelayString = "${app.event-history.initial-delay:1m}",
        fixedDelayString = "${app.event-history.cleanup-interval:1h}")
public void deleteOld() {
    Instant now = Instant.now(clock);
    int published = deleteInBatches("""
            DELETE FROM outbox_events WHERE id IN (
                SELECT id FROM outbox_events WHERE published_at < :before
                LIMIT :limit FOR UPDATE SKIP LOCKED)
            """, now.minus(keepPublished));
    int processed = deleteInBatches("""
            DELETE FROM processed_events WHERE event_id IN (
                SELECT event_id FROM processed_events WHERE processed_at < :before
                LIMIT :limit FOR UPDATE SKIP LOCKED)
            """, now.minus(keepProcessed));
```

## Failure and limits

Unpublished rows have no publication timestamp and escape this age filter. Extending replay beyond retained markers can repeat business effects.

## How to check

Compare the replayWithin binding in EventMessagingConfiguration with keepProcessed and inspect [EventHistoryCleanupIntegrationTest](../../services/inventory-service/src/test/java/com/apirat/shop/inventory/EventHistoryCleanupIntegrationTest.java) for the retained rows.

Related · [What if Kafka stops after an order is saved?](outbox.md)

---

Previous · [Why does a repeated message usually change stock only once?](deduplication.md) · Next · [Where does a repeatedly failing message go?](dead-letters.md)
