# What if Kafka stops after an order is saved?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

The outbox is a table of messages waiting to leave the same database as the sale. A publisher can pick them up after the request ends.

```mermaid
flowchart TD
    A["Committed outbox"] --> B["Send keyed records"]
    B --> C["Mark acknowledged IDs"]
```

## How it works

[OutboxPublisher.java · L105–119](../../service-support/src/main/java/com/apirat/shop/support/messaging/OutboxPublisher.java#L105-L119)

```java
jdbcClient.sql("SET LOCAL idle_in_transaction_session_timeout = '30s'").update();
boolean lockAcquired = jdbcClient
        .sql("SELECT pg_try_advisory_xact_lock(:key)")
        .param("key", PUBLISHER_LOCK_KEY)
        .query(Boolean.class)
        .single();
if (!lockAcquired) {
    return 0;
}

List<OutboxRow> rows = jdbcClient
        .sql("""
                SELECT id, event_type, aggregate_type, aggregate_id, CAST(payload AS TEXT) AS payload, trace_parent,
                       created_at
                FROM outbox_events
```

An advisory transaction lock elects a publisher for this batch. It scans up to 500 unpublished rows by creation time and ID, groups by key and marks successful sends. A scheduled poll defaults to one second.

[OutboxPublisher.java · L135–144](../../service-support/src/main/java/com/apirat/shop/support/messaging/OutboxPublisher.java#L135-L144)

```java
int published = 0;
for (List<OutboxRow> round : rounds(rows, OutboxRow::key)) {
    List<UUID> sent = sendTogether(round);
    if (!sent.isEmpty()) {
        jdbcClient
                .sql("UPDATE outbox_events SET published_at = :now WHERE id IN (:ids)")
                .param("now", OffsetDateTime.now(clock))
                .param("ids", sent)
                .update();
    }
```

## Failure and limits

Kafka can accept a message before the database marks it. A crash then causes redelivery. Check OutboxStuck and broker availability before considering intervention.

## How to check

Inspect [OutboxPublisherTest](../../service-support/src/test/java/com/apirat/shop/support/messaging/OutboxPublisherTest.java) and the sendTogether rounds. Verify that failed sends cannot be marked by an unrelated successful key.

Related · [How far back does duplicate protection reach?](retention.md)

---

Previous · [What survives a failed placement?](transactions.md) · Next · [Why does a repeated message usually change stock only once?](deduplication.md)
