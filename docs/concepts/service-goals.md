# Which slow checkouts count against the goal?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

A buyer needs to reach payment promptly. The checkout objective measures readiness within five seconds separately from the eventual payment result.

```mermaid
flowchart TD
    A["Count eligible checkouts"] --> B["Compute bad fraction"]
    B --> C["Alert on sustained burn"]
```

## How it works

[slo.yml · L34–46](../../docker/prometheus/slo.yml#L34-L46)

```yaml
- record: slo:budget
  labels: { slo: checkouts }
  expr: vector(0.005)
- record: slo:events:rate5m
  labels: { slo: checkouts }
  expr: >-
    sum(rate(apirat_checkout_seconds_count{status="PENDING_PAYMENT"}[5m]))
    + (sum(rate(apirat_checkout_seconds_count{status="CANCELLED", reason="STOCK_TIMEOUT"}[5m])) or vector(0))
- record: slo:bad_events:rate5m
  labels: { slo: checkouts }
  expr: >-
    slo:events:rate5m{slo="checkouts"}
    - ignoring(slo) sum(rate(apirat_checkout_seconds_bucket{status="PENDING_PAYMENT", le="5.0"}[5m]))
```

The denominator counts payment-ready events and stock timeouts. The good bucket includes readiness by five seconds. Sold-out decisions are excluded. A 0.005 error budget corresponds to 99.5 percent.

[slo.yml · L62–75](../../docker/prometheus/slo.yml#L62-L75)

```yaml
- alert: GoalAtRiskNow
  expr: >-
    slo:burn:rate1h > 14.4 and slo:burn:rate5m > 14.4
    and avg_over_time(slo:events:rate5m[1h]) * 3600 > 30
  # Later than the alert about a cause, which holds this one back (alertmanager.yml)
  for: 2m
  annotations:
    summary: "{{ $labels.slo }}: at this speed the share of errors for 30 days is used up in 2 days; see /d/goals"
- alert: GoalAtRisk
  expr: >-
    slo:burn:rate6h > 6 and slo:burn:rate30m > 6
    and avg_over_time(slo:events:rate5m[6h]) * 21600 > 30
  annotations:
    summary: "{{ $labels.slo }}: at this speed the share of errors for 30 days is used up in 5 days; see /d/goals"
```

## Failure and limits

Fast burn needs both one hour and five minutes above 14.4 times budget. Slower burn pairs six hours and thirty minutes above six. Both require over 30 estimated events in the long window.

## How to check

Use the README promtool command and inspect slo.test.yml. Compare the request goal excluding live streams with the speed goal also excluding CSV. Rule tests do not measure achieved uptime.

Related · [How can one order be followed across Kafka?](tracing.md)

---

Previous · [Can a slow screen be visible when the API looks fast?](browser-health.md) · Next · [Where should an operator look when orders stop moving?](incident-triage.md)
