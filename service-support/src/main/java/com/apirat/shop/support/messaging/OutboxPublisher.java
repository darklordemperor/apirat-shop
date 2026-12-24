package com.apirat.shop.support.messaging;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Relays committed outbox rows to Kafka in creation order, at least once. Consumers deduplicate by eventId.
 */
public class OutboxPublisher implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH_SIZE = 50;
    private static final long SEND_TIMEOUT_SECONDS = 15;
    /**
     * Only one instance publishes at a time, which preserves ordering when the service is scaled out. Every service
     * has its own database and PostgreSQL locks belong to one database, so they can all use the same key.
     */
    private static final long PUBLISHER_LOCK_KEY = 7_201_001L;

    private final JdbcClient jdbcClient;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactionTemplate;
    private final Clock clock;
    private final EventTraces traces;
    private final Lock publishing = new ReentrantLock();
    private final AtomicBoolean waiting = new AtomicBoolean();
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(Thread.ofPlatform().name("outbox").daemon().factory());

    public OutboxPublisher(
            JdbcClient jdbcClient,
            KafkaTemplate<String, String> kafkaTemplate,
            PlatformTransactionManager transactionManager,
            Clock clock,
            EventTraces traces
    ) {
        this.jdbcClient = jdbcClient;
        this.kafkaTemplate = kafkaTemplate;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.clock = clock;
        this.traces = traces;
    }

    /**
     * Publishes at once instead of waiting for the next poll. Asked for again while it waits, it runs only once. The
     * poll remains for what could not be sent.
     */
    public void publishSoon() {
        if (waiting.compareAndSet(false, true)) {
            worker.execute(() -> {
                waiting.set(false);
                try {
                    publishPending();
                } catch (RuntimeException ex) {
                    log.warn("The outbox waits for the next poll: {}", ex.toString());
                }
            });
        }
    }

    @Override
    public void close() {
        worker.shutdown();
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:1000}")
    public void publishPending() {
        // One thread at a time: the second would not get the lock of the database and leave its events behind
        publishing.lock();
        try {
            Integer published;
            do {
                published = transactionTemplate.execute(status -> publishBatch());
            } while (published != null && published == BATCH_SIZE);
        } finally {
            publishing.unlock();
        }
    }

    private int publishBatch() {
        boolean lockAcquired = jdbcClient.sql("SELECT pg_try_advisory_xact_lock(:key)")
                .param("key", PUBLISHER_LOCK_KEY)
                .query(Boolean.class)
                .single();
        if (!lockAcquired) {
            return 0;
        }

        List<OutboxRow> rows = jdbcClient.sql("""
                        SELECT id, event_type, aggregate_type, aggregate_id, CAST(payload AS TEXT) AS payload, trace_parent,
                               created_at
                        FROM outbox_events
                        WHERE published_at IS NULL
                        ORDER BY created_at, id
                        LIMIT :limit
                        """)
                .param("limit", BATCH_SIZE)
                .query((rs, rowNum) -> new OutboxRow(
                        rs.getObject("id", UUID.class),
                        rs.getString("event_type"),
                        rs.getString("aggregate_type"),
                        rs.getString("aggregate_id"),
                        rs.getString("payload"),
                        rs.getString("trace_parent"),
                        rs.getTimestamp("created_at").getTime()))
                .list();

        int published = 0;
        for (OutboxRow row : rows) {
            if (!traces.resume(row.traceParent(), "outbox " + row.topic(), () -> send(row))) {
                break; // Keep order: retry from this row on the next poll
            }
            jdbcClient.sql("UPDATE outbox_events SET published_at = :now WHERE id = :id")
                    .param("now", OffsetDateTime.now(clock))
                    .param("id", row.id())
                    .update();
            published++;
        }
        return published;
    }

    private boolean send(OutboxRow row) {
        try {
            ProducerRecord<String, String> event = new ProducerRecord<>(row.topic(), row.key(), row.payload());
            EventDelays.stamp(event, row.createdAtMillis());
            kafkaTemplate.send(event).get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            log.info("Sent {} of {} {}", row.topic(), row.aggregateType(), row.key());
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception ex) {
            log.warn("Outbox event {} ({}) not published, will retry: {}", row.id(), row.topic(), ex.toString());
            return false;
        }
    }

    private record OutboxRow(
            UUID id, String topic, String aggregateType, String key, String payload, String traceParent,
            long createdAtMillis) {
    }
}
