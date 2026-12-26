# How can one order be followed across Kafka?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

An HTTP request ID helps search logs. A trace connects timed pieces of work, including consumers running after the browser response.

```mermaid
flowchart TD
    A["Request span"] --> B["Stored trace parent"]
    B --> C["Consumer span"]
```

## How it works

[JdbcEventOutbox.java · L51–58](../../service-support/src/main/java/com/apirat/shop/support/messaging/JdbcEventOutbox.java#L51-L58)

```java
.param("aggregateType", aggregateType)
.param("aggregateId", aggregateId)
.param("eventType", topic)
.param("payload", jsonMapper.writeValueAsString(envelope))
.param("requestId", requestId)
.param("traceParent", traces.current())
.param("createdAt", OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC))
.update();
```

The outbox captures the current trace parent. The consumer extracts context, scopes the span around the handler and closes it even after failure. Monitoring connects Grafana, Jaeger and Loki: a log line has a button to its trace, and each step of a trace one to its log lines. Programs that are not written in Java have log lines but no trace.

[EventTraces.java · L51–65](../../service-support/src/main/java/com/apirat/shop/support/messaging/EventTraces.java#L51-L65)

```java
/** Runs the action as a part of the given trace, or outside of any when it is null. */
<T> T resume(String traceParent, String name, Supplier<T> action) {
    if (traceParent == null) {
        return action.get();
    }
    Span span = propagator
            .extract(Map.of(TRACE_PARENT, traceParent), Map::get)
            .name(name)
            .start();
    try (Tracer.SpanInScope ignored = tracer.withSpan(span)) {
        return action.get();
    } finally {
        span.end();
    }
}
```

## Failure and limits

A missing parent still allows the action. Missing trace data alone cannot prove the event was lost. Compare the outbox and consumer state using a synthetic order.

## How to check

Read consumersContinueTheTraceOfAnEvent in [CheckoutIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CheckoutIntegrationTest.java). With monitoring enabled start at the order dashboard, select a trace and inspect its service logs.

Related · [What if Kafka stops after an order is saved?](outbox.md)

---

Previous · [Will the gateway repeat a failed purchase?](circuit-breakers.md) · Next · [Can a slow screen be visible when the API looks fast?](browser-health.md)
