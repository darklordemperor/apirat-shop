# Where should an operator look when orders stop moving?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Delivery and diagnosis

An operator sees a cluster of pending purchases. Compare publication delay, failed consumption and exhausted refunds before deciding which team needs the incident.

```mermaid
flowchart TD
    A["Check service targets"] --> B["Inspect backlog and failures"]
    B --> C["Identify affected service"]
```

## How it works

[alerts.yml · L19–30](../../docker/prometheus/alerts.yml#L19-L30)

```yaml
- alert: DeadLettersWaiting
  expr: apirat_dead_letters_pending > 0
  annotations:
    summary: "{{ $labels.service }} could not process {{ $value }} events; decide in the Admin Console"
- alert: OutboxStuck
  expr: apirat_outbox_oldest_age_seconds > 60
  for: 1m
  annotations:
    summary: "{{ $labels.service }} has not published an event for {{ $value }} seconds; check Kafka"
- alert: RefundsGivenUp
  expr: apirat_refunds_given_up > 0
  annotations:
```

An unpublished event older than 60 seconds for a minute triggers OutboxStuck. Pending dead letters and exhausted refunds have separate alerts. Alertmanager groups by alert name.

[alertmanager.yml · L8–13](../../docker/prometheus/alertmanager.yml#L8-L13)

```yaml
route:
  receiver: admins
  group_by: [alertname]
  group_wait: 10s
  group_interval: 5m
  repeat_interval: 4h
```

## Failure and limits

Local alerts go to Mailpit. On a public server [alertmanager.sh](../../docker/prometheus/alertmanager.sh) sends them to `ALERT_EMAIL`. Silence may mean monitoring is disabled, or that the whole server is gone. Check the service target and event age before interpreting an empty inbox. Avoid replay during diagnosis.

## How to check

Run the two rule fixtures from README. On an isolated monitoring stack compare the health dashboard with Prometheus targets and the local mailbox. A fixture cannot test routing to a real responder.

Related · [Can a slow screen be visible when the API looks fast?](browser-health.md)

---

Previous · [Which slow checkouts count against the goal?](service-goals.md) · Next · [Will a renamed response field break the storefront build?](api-contracts.md)
