# Can the shop keep taking orders after one container dies?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Build and operations

The optional HA overlay puts redundant processes on the same machine. PostgreSQL uses Patroni, Kafka replicates records and Redis uses Sentinel.

```mermaid
flowchart TD
    A["HA overlay"] --> B["Replicated services"]
    B --> C["Reduced capacity during failure"]
```

## How it works

[patroni.yml · L9–16](../../docker/postgres/patroni.yml#L9-L16)

```yaml
loop_wait: 5
retry_timeout: 5
# What a customer was told to be saved is on both, so nothing of it is lost when the other one takes over. Without
# a standby the main one goes on alone
synchronous_mode: true
# The main one also goes on while etcd is away, as long as it reaches the other one
failsafe_mode: true
postgresql:
```

Synchronous mode is configured but the primary can continue alone without a standby. Kafka defaults to three copies and a minimum of two in sync for fully acknowledged writes.

[compose.ha.yaml · L74–79](../../compose.ha.yaml#L74-L79)

```yaml
KAFKA_DEFAULT_REPLICATION_FACTOR: 3
KAFKA_MIN_INSYNC_REPLICAS: 2
KAFKA_OFFSETS_TOPIC_REPLICATION_FACTOR: 3
KAFKA_TRANSACTION_STATE_LOG_REPLICATION_FACTOR: 3
KAFKA_TRANSACTION_STATE_LOG_MIN_ISR: 2
KAFKA_GROUP_INITIAL_REBALANCE_DELAY_MS: 0
```

## Failure and limits

A degraded database can lack a second current copy. Host loss, single object storage and the transition between Kafka layouts remain risks. Failover timings are environment-specific.

## How to check

Validate base plus compose.ha.yaml with config --quiet. Check replica counts and the producer acknowledgements. No container needs to be killed.

Related · [Will the gateway repeat a failed purchase?](circuit-breakers.md)

---

Previous · [What happens if a replacement never becomes healthy?](rolling-updates.md) · Next · [Does a successful database dump include pictures?](backup.md)
