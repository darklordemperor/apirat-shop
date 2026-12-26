# Can a new consumer read an older message?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Persistence and events

A queued event may outlive the release that wrote it. Shared examples capture both today’s fields and selected earlier shapes.

```mermaid
flowchart TD
    A["Saved JSON sample"] --> B["Current mapper"]
    B --> C["Check old event readability"]
```

## How it works

[EventContractTest.java · L32–37](../../shared-contracts/src/test/java/com/apirat/shop/contracts/events/EventContractTest.java#L32-L37)

```java
@MethodSource("events")
void everyFieldIsSentAndReadAsInTheSample(Class<?> event) {
    String sample = "events/" + topicOf(event);
    ContractSamples.assertSends(sample, event);
    ContractSamples.assertReads(sample, event);
}
```

The current sample is checked for writing and reading. The older sample filename identifies the topic and the test asks the current mapper to read it.

[EventContractTest.java · L39–47](../../shared-contracts/src/test/java/com/apirat/shop/contracts/events/EventContractTest.java#L39-L47)

```java
@ParameterizedTest
@MethodSource("oldSamples")
void eventsOfEarlierVersionsCanStillBeRead(Path file) throws Exception {
    String topic = file.getFileName().toString().replaceFirst("\\.before-.*", "");
    Class<?> event =
            events().filter(type -> topicOf(type).equals(topic)).findFirst().orElseThrow();
    String json = Files.readString(file);
    assertDoesNotThrow(() -> MAPPER.readValue(json, event));
}
```

## Failure and limits

Successful deserialization cannot prove that an old consumer understands a new business meaning. Keep earlier samples when changing a field and review semantics separately.

## How to check

Compare the before-wallet and before-renewal files in events-old with their current topics. Run the shared-contracts tests to check compatibility without Kafka.

Related · [How does an open tab hear about a reply?](live-updates.md)

---

Previous · [Where does a repeatedly failing message go?](dead-letters.md) · Next · [How can an admin find a missing refund or stock movement?](books.md)
