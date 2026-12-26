# How does an open tab hear about a reply?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

Server-sent events let the server signal a browser over a long HTTP response. A tab can then refresh the affected view.

```mermaid
flowchart TD
    A["Kafka hint"] --> B["Connected user stream"]
    B --> C["Browser refresh"]
```

## How it works

[LiveEventsListener.java · L26–29](../../services/user-service/src/main/java/com/apirat/shop/user/infrastructure/messaging/LiveEventsListener.java#L26-L29)

```java
private static final Logger log = LoggerFactory.getLogger(LiveEventsListener.class);
private static final String OWN_GROUP = "${spring.kafka.consumer.group-id}-live-${random.uuid}";
private static final String ONLY_NEW = "auto.offset.reset=latest";
private static final TypeReference<EventEnvelope<ChatChangedEvent>> CHAT = new TypeReference<>() {};
```

Each user-service instance gets its own group for live signals. The browser opens /api/v1/live and signals a refresh on connection. A closed source schedules another attempt.

[live-updates.ts · L62–76](../../frontend/src/app/core/live-updates.ts#L62-L76)

```typescript
const source = new EventSource('/api/v1/live');
let retry: ReturnType<typeof setTimeout> | undefined;
source.onopen = () => {
  this.connected.set(true);
  this.events.next(null);
};
source.onerror = () => {
  this.connected.set(false);
  // The browser tries again by itself, but not after an answer like 401 or 502
  if (source.readyState === EventSource.CLOSED) {
    retry = setTimeout(() => this.attempt.update((count) => count + 1), RETRY_AFTER_MS);
  }
};
source.addEventListener('notification', () => this.events.next({ kind: 'notification' }));
source.addEventListener('chat', (event) =>
```

## Failure and limits

Only new signals are expected. An offline tab needs fresh state after reconnecting. The browser cleans up the timer and stream, and the server bounds connections per user.

## How to check

Read the cleanup returned by connect and MAX_PER_USER in LiveConnections. Expect a limit of ten per user on an instance. Compare this stream with checkout polling.

Related · [Can a new consumer read an older message?](event-contracts.md)

---

Previous · [How can an admin find a missing refund or stock movement?](books.md) · Next · [How long does order news stay visible?](inbox.md)
