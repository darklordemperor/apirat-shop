# Where does a repeatedly failing message go?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A malformed message should not keep a partition waiting indefinitely. A dead-letter topic holds failures for inspection.

```mermaid
flowchart TD
    A["Consumer error"] --> B["Retry eligible failures"]
    B --> C["Dead-letter inbox"]
```

## How it works

[DeadLetters.java · L23–33](../../service-support/src/main/java/com/apirat/shop/support/messaging/DeadLetters.java#L23-L33)

```java
static DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate) {
    DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(
            kafkaTemplate,
            (record, exception) -> new TopicPartition(record.topic() + SUFFIX, -1));
    ExponentialBackOff backOff = new ExponentialBackOff(500, 2);
    backOff.setMaxInterval(10_000);
    backOff.setMaxElapsedTime(60_000);
    DefaultErrorHandler errorHandler = new DefaultErrorHandler(recoverer, backOff);
    errorHandler.addNotRetryableExceptions(
            JacksonException.class, IllegalArgumentException.class, DataIntegrityViolationException.class);
    return errorHandler;
```

Retry delay starts at 500 milliseconds, doubles to a ten-second ceiling and uses a one-minute elapsed setting. Mapping, invalid argument and integrity failures are classified separately. The admin inbox exposes decisions.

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
