# Can a slow screen be visible when the API looks fast?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

Page rendering and interaction happen on the buyer’s device. Browser reports complement the gateway timing metrics.

```mermaid
flowchart TD
    A["Browser measurements"] --> B["Report budget"]
    B --> C["Gateway metrics and errors"]
```

## How it works

[browser-reports.ts · L70–80](../../frontend/src/app/core/browser-reports.ts#L70-L80)

```typescript
    }
    await landed;
    const { onCLS, onFCP, onINP, onLCP, onTTFB } = await import('web-vitals');
    this.landingPage = this.page();
    for (const measure of [onCLS, onFCP, onINP, onLCP, onTTFB]) {
      measure(({ name, value }) => this.addVital({ name, value }));
    }
  } catch {
    // Without them everything works as well
  }
}
```

The client registers web vital callbacks. The gateway applies a reporting budget before recording measurements and errors. Server-side maps can translate production positions to source locations.

[BrowserReportController.java · L47–59](../../services/api-gateway/src/main/java/com/apirat/shop/gateway/web/BrowserReportController.java#L47-L59)

```java
return userKey.resolve(exchange)
        .switchIfEmpty(visitorKey.resolve(exchange))
        .defaultIfEmpty("unknown")
        .flatMap(key -> limiter.isAllowed("browser-reports", key))
        .map(answer -> {
            if (!answer.isAllowed()) {
                return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                        .build();
            }
            report.vitals().forEach(vital -> record(report.page(), vital));
            report.failures().forEach(this::record);
            return ResponseEntity.noContent().build();
        });
```

## Failure and limits

Throttled reports can be absent. A fast server percentile does not establish that a slow device rendered promptly. Keep source maps outside the public asset tree.

## How to check

Inspect [BrowserReportTest](../../services/api-gateway/src/test/java/com/apirat/shop/gateway/BrowserReportTest.java) and the output of the frontend build. Check map relocation and compare layout shift with timing metrics on the health dashboard.

Related · [Where should an operator look when orders stop moving?](incident-triage.md)

---

Previous · [How can one order be followed across Kafka?](tracing.md) · Next · [Which slow checkouts count against the goal?](service-goals.md)
