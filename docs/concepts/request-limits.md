# Why does a busy customer get 429 while another can browse?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

Gateways share Redis request budgets. A burst allows several quick calls before the steady refill rate matters.

```mermaid
flowchart TD
    A["Request identity"] --> B["Redis budget"]
    B --> C["Forward or return 429"]
```

## How it works

[application.yml · L16–22](../../services/api-gateway/src/main/resources/application.yml#L16-L22)

```yaml
rate-limit:
  user:
    per-second: ${RATE_LIMIT_USER_PER_SECOND:50}
    burst: ${RATE_LIMIT_USER_BURST:150}
  visitor:
    per-second: ${RATE_LIMIT_VISITOR_PER_SECOND:100}
    burst: ${RATE_LIMIT_VISITOR_BURST:300}
```

A signed-in user gets 50 per second with a burst of 150. A visitor address gets 100 and 300. The test changes addresses for the same user.

[RateLimitTest.java · L63–69](../../services/api-gateway/src/test/java/com/apirat/shop/gateway/RateLimitTest.java#L63-L69)

```java
void aBusyUserIsStoppedWithoutStoppingOthers() {
    String busy = "busy-" + UUID.randomUUID();
    // At least the first three, and never all: a slow computer may get one or two more
    assertThat(statusesOf(busy, "203.0.113.1")).startsWith(204, 204, 204).contains(429);
    // Another address does not help the same user, and another user at the same address is not affected
    assertThat(statusesOf(busy, "203.0.113.2")).contains(429);
    assertThat(statusesOf("calm-" + UUID.randomUUID(), "203.0.113.1")).startsWith(204, 204, 204);
```

## Failure and limits

Shared addresses can compete for one budget. Check TRUSTED_PROXY_HOPS at the web server before raising limits. Browser reports have a separate limiter.

## How to check

Compare visitorsAreCountedByAddress and aBusyUserIsStoppedWithoutStoppingOthers. Expect address changes to leave a signed-in budget shared.

Related · [Why might two visitors see the same older price?](page-cache.md)

---

Previous · [Why must a customer settle open business before leaving?](account-deletion.md) · Next · [What arrives before Angular starts?](rendering.md)
