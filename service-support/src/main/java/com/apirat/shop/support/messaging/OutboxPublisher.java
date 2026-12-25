package com.apirat.shop.support.messaging;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Relays committed outbox rows to Kafka at least once. Consumers deduplicate by eventId. Events about the same thing
 * (they have the same key) go out in creation order, one after the other; the others go out together.
 */
public class OutboxPublisher implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    private static final int BATCH_SIZE = 500;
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
    private final ExecutorService worker = Executors.newSingleThreadExecutor(
            Thread.ofPlatform().name("outbox").daemon().factory());

    public OutboxPublisher(
            JdbcClient jdbcClient,
            KafkaTemplate<String, String> kafkaTemplate,
            PlatformTransactionManager transactionManager,
            Clock clock,
            EventTraces traces) {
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
        // An instance that hangs must not keep the lock: the other one takes over. Longer than sending may take
        jdbcClient.sql("SET LOCAL idle_in_transaction_session_timeout = '30s'").update();
        boolean lockAcquired = jdbcClient
                .sql("SELECT pg_try_advisory_xact_lock(:key)")
                .param("key", PUBLISHER_LOCK_KEY)
                .query(Boolean.class)
                .single();
        if (!lockAcquired) {
            return 0;
        }

        List<OutboxRow> rows = jdbcClient
                .sql("""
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
        for (List<OutboxRow> round : rounds(rows, OutboxRow::key)) {
            List<UUID> sent = sendTogether(round);
            if (!sent.isEmpty()) {
                jdbcClient
                        .sql("UPDATE outbox_events SET published_at = :now WHERE id IN (:ids)")
                        .param("now", OffsetDateTime.now(clock))
                        .param("ids", sent)
                        .update();
            }
            published += sent.size();
            if (sent.size() < round.size()) {
                break; // A later event must not overtake the one that failed: the next poll tries again
            }
        }
        return published;
    }

    /** The first event of every key, then the second of every key, and so on. */
    static <T> List<List<T>> rounds(List<T> rows, Function<T, String> key) {
        Map<String, Integer> seen = new HashMap<>();
        List<List<T>> rounds = new ArrayList<>();
        for (T row : rows) {
            int round = seen.merge(key.apply(row), 1, Integer::sum) - 1;
            if (round == rounds.size()) {
                rounds.add(new ArrayList<>());
            }
            rounds.get(round).add(row);
        }
        return rounds;
    }

    /** Returns the events that Kafka has. */
    private List<UUID> sendTogether(List<OutboxRow> round) {
        List<CompletableFuture<?>> answers = new ArrayList<>();
        for (OutboxRow row : round) {
            CompletableFuture<?> answer = traces.resume(row.traceParent(), "outbox " + row.topic(), () -> send(row));
            answers.add(answer);
            if (answer.isCompletedExceptionally()) {
                break; // Kafka does not answer: every other event would wait for it as long as this one did
            }
        }
        try {
            CompletableFuture.allOf(answers.toArray(CompletableFuture[]::new))
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException ex) {
            log.warn("Not every outbox event was published, will retry: {}", ex.toString());
        }
        List<UUID> sent = new ArrayList<>();
        for (int i = 0; i < answers.size(); i++) {
            if (answers.get(i).isDone() && !answers.get(i).isCompletedExceptionally()) {
                sent.add(round.get(i).id());
            }
        }
        return sent;
    }

    private CompletableFuture<?> send(OutboxRow row) {
        ProducerRecord<String, String> event = new ProducerRecord<>(row.topic(), row.key(), row.payload());
        EventDelays.stamp(event, row.createdAtMillis());
        try {
            return kafkaTemplate
                    .send(event)
                    .thenRun(traces.inCurrentTrace(
                            () -> log.info("Sent {} of {} {}", row.topic(), row.aggregateType(), row.key())));
        } catch (RuntimeException ex) {
            return CompletableFuture.failedFuture(ex);
        }
    }

    private record OutboxRow(
            UUID id,
            String topic,
            String aggregateType,
            String key,
            String payload,
            String traceParent,
            long createdAtMillis) {}
}
