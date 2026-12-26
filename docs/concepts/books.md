# How can an admin find a missing refund or stock movement?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

Order service sends a statement of expected results. Inventory and mock payment compare that statement with their own records and report differences.

```mermaid
flowchart TD
    A["Order statement"] --> B["Compare stock and money"]
    B --> C["Report differences only"]
```

## How it works

[application.yml · L61–66](../../services/order-service/src/main/resources/application.yml#L61-L66)

```yaml
books:
  # When the other services compare their records with ours, in Bangkok, and how far back
  cron: ${BOOKS_CRON:0 30 3 * * *}
  look-back: 35d
  # What changed later than this is left for the next night: its events may still be on their way
  settle-within: ${BOOKS_SETTLE_WITHIN:1h}
```

A Bangkok day claim coordinates the 03:30 job. It considers 35 days, normally excludes the newest hour and sends groups of up to 100 checkouts. Even an empty run can send a signal.

[SendBooksUseCase.java · L49–69](../../services/order-service/src/main/java/com/apirat/shop/order/application/usecase/SendBooksUseCase.java#L49-L69)

```java
    Instant now = Instant.now(clock);
    boolean first = transactions.inTransaction(() -> books.claim(LocalDate.ofInstant(now, BANGKOK), now));
    return first ? send() : 0;
}

public int send() {
    Instant now = Instant.now(clock);
    // Events may still be on their way for what changed just now
    Instant until = now.minus(settleWithin);
    List<UUID> finished = books.findFinished(now.minus(lookBack), until);
    // Also without any checkout, so that the others know they were asked
    for (int from = 0; from == 0 || from < finished.size(); from += PER_EVENT) {
        List<UUID> some = finished.subList(from, Math.min(from + PER_EVENT, finished.size()));
        transactions.inTransaction(() -> {
            List<OrderBooksEvent.Checkout> checkouts = some.isEmpty() ? List.of() : books.read(some);
            outbox.append(
                    OrderBooksEvent.TOPIC,
                    "books",
                    UUID.randomUUID().toString(),
                    now,
                    new OrderBooksEvent(until, checkouts));
```

## Failure and limits

The comparison cannot repair data. A claim and the individual batches have separate commits. If a run stops midway check both freshness and coverage before concluding everything agrees.

## How to check

Compare both BookComparisonIntegrationTest classes and inspect BooksDiffer and BooksNotCompared. The latter checks age beyond two days. Use the admin books view for detail.

Related · [Where should an operator look when orders stop moving?](incident-triage.md)

---

Previous · [Can a new consumer read an older message?](event-contracts.md) · Next · [How does an open tab hear about a reply?](live-updates.md)
