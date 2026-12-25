# Where does a repeatedly failing message go?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A malformed message should not keep a partition waiting indefinitely. A dead-letter topic holds failures for inspection.

```mermaid
flowchart TD
    A["Consumer error"] --> B["Retry eligible failures"]
    B --> C["Dead-letter inbox"]
```

## How it works

[DeadLetters.java · L25–41](../../service-support/src/main/java/com/apirat/shop/support/messaging/DeadLetters.java#L25-L41)

```java
static DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate) {
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
            kafkaTemplate, (record, exception) -> new TopicPartition(record.topic() + SUFFIX, -1));
    DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, pausesAfter(null));
    errorHandler.setBackOffFunction((record, exception) -> pausesAfter(exception));
    errorHandler.addNotRetryableExceptions(
            JacksonException.class, IllegalArgumentException.class, DataIntegrityViolationException.class);
    return errorHandler;
}

static BackOff pausesAfter(Exception exception) {
    ExponentialBackOff backOff = new ExponentialBackOff(500, 2);
    backOff.setMaxInterval(10_000);
    if (!DatabaseFailure.isUnreachable(exception)) {
        backOff.setMaxElapsedTime(60_000);
    }
    return backOff;
```

Retry delay starts at 500 milliseconds, doubles to a ten-second ceiling and uses a one-minute elapsed setting. While the database cannot be reached no event could succeed, so there the minute does not count: the consumer waits, and an outage of an hour leaves no pile of dead letters behind. Mapping, invalid argument and integrity failures are classified separately. The admin inbox exposes decisions.

[DeadLetterController.java · L32–46](../../service-support/src/main/java/com/apirat/shop/support/web/DeadLetterController.java#L32-L46)

```java
@GetMapping
public List<DeadLetter> listPending() {
    return deadLetters.findPending();
}

@PostMapping("/{id}/replay")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void replay(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    check(deadLetters.replay(id, jwt.getSubject()));
}

@PostMapping("/{id}/discard")
@ResponseStatus(HttpStatus.NO_CONTENT)
public void discard(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
    check(deadLetters.discard(id, jwt.getSubject()));
```

## Failure and limits

Replay sends work back into processing and discard resolves it without applying the change. Neither is a diagnostic read. Check the cause, age and previous decision before any authorized action.

## How to check

Read DeadLetterAccessTest and inspect the pending count via DeadLettersWaiting. Do not post to replay or discard as a check.

Related · [Why does a repeated message usually change stock only once?](deduplication.md)

---

Previous · [How far back does duplicate protection reach?](retention.md) · Next · [Can a new consumer read an older message?](event-contracts.md)
