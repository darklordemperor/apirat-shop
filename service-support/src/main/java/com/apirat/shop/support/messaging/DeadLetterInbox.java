package com.apirat.shop.support.messaging;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Copies the dead letters of this service into its database, where an admin can send them to their topic again
 * or give up on them. An event that fails again comes back as a new dead letter.
 */
public class DeadLetterInbox {

    private static final Logger log = LoggerFactory.getLogger(DeadLetterInbox.class);
    private static final int LIST_LIMIT = 100;
    private static final int MAX_ERROR_LENGTH = 1000;
    private static final long SEND_TIMEOUT_SECONDS = 15;
    private static final String CAUSED_BY = "Caused by: ";

    private final JdbcClient jdbcClient;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private final String consumerGroup;
    private final Duration replayWithin;

    public DeadLetterInbox(
            JdbcClient jdbcClient,
            KafkaTemplate<String, String> kafkaTemplate,
            TransactionTemplate transactions,
            Clock clock,
            String consumerGroup,
            Duration replayWithin) {
        this.jdbcClient = jdbcClient;
        this.kafkaTemplate = kafkaTemplate;
        this.transactions = transactions;
        this.clock = clock;
        this.consumerGroup = consumerGroup;
        this.replayWithin = replayWithin;
    }

    public record DeadLetter(UUID id, String topic, String messageKey, String error, Instant failedAt) {}

    public enum Resolution {
        REPLAYED,
        DISCARDED
    }

    /** The outcome of a decision; {@code EXPIRED} and {@code NOT_FOUND} changed nothing. */
    public enum Result {
        DONE,
        NOT_FOUND,
        EXPIRED
    }

    /**
     * Services share dead-letter topics when they consume the same event, so everyone reads all of them and
     * keeps only what its own consumer group could not process.
     */
    @KafkaListener(
            topicPattern = ".*" + DeadLetters.SUFFIX,
            groupId = "${spring.kafka.consumer.group-id}" + DeadLetters.SUFFIX,
            containerFactory = "deadLetterListenerContainerFactory")
    public void store(ConsumerRecord<String, String> message) {
        if (!consumerGroup.equals(text(message, KafkaHeaders.DLT_ORIGINAL_CONSUMER_GROUP)) || message.value() == null) {
            return;
        }
        String topic = message.topic().substring(0, message.topic().length() - DeadLetters.SUFFIX.length());
        String error = storable(rootCause(message));
        boolean stored = jdbcClient
                        .sql("""
                        INSERT INTO dead_letters
                            (id, topic, message_key, payload, error, source_partition, source_offset, failed_at)
                        VALUES (:id, :topic, :key, :payload, :error, :partition, :offset, :failedAt)
                        ON CONFLICT (topic, source_partition, source_offset, failed_at) DO NOTHING
                        """)
                        .param("id", UUID.randomUUID())
                        .param("topic", topic)
                        .param("key", storable(message.key()))
                        .param("payload", storable(message.value()))
                        .param("error", error.substring(0, Math.min(MAX_ERROR_LENGTH, error.length())))
                        .param("partition", message.partition())
                        .param("offset", message.offset())
                        .param("failedAt", JdbcTimestamps.toUtc(Instant.ofEpochMilli(message.timestamp())))
                        .update()
                == 1;
        if (stored) {
            log.error("Event from {} could not be processed and waits for a decision: {}", topic, error);
        }
    }

    /** Oldest first, because that is also the best order to replay them in. */
    public List<DeadLetter> findPending() {
        return jdbcClient
                .sql("""
                        SELECT id, topic, message_key, error, failed_at FROM dead_letters
                        WHERE status = 'PENDING' ORDER BY failed_at, id LIMIT :limit
                        """)
                .param("limit", LIST_LIMIT)
                .query((rs, rowNum) -> new DeadLetter(
                        rs.getObject("id", UUID.class),
                        rs.getString("topic"),
                        rs.getString("message_key"),
                        rs.getString("error"),
                        JdbcTimestamps.instant(rs, "failed_at")))
                .list();
    }

    /**
     * Every consumer of the topic receives a replayed event again. Those that processed it before skip it by its
     * id, which they remember for a limited time, so old events can only be discarded.
     */
    public Result replay(UUID id, String decidedBy) {
        return transactions.execute(status -> {
            Optional<Stored> found = lockPending(id);
            if (found.isEmpty()) {
                return Result.NOT_FOUND;
            }
            Stored letter = found.get();
            if (letter.failedAt().isBefore(Instant.now(clock).minus(replayWithin))) {
                return Result.EXPIRED;
            }
            send(letter);
            resolve(id, Resolution.REPLAYED, decidedBy);
            return Result.DONE;
        });
    }

    public Result discard(UUID id, String decidedBy) {
        return transactions.execute(status -> {
            if (lockPending(id).isEmpty()) {
                return Result.NOT_FOUND;
            }
            resolve(id, Resolution.DISCARDED, decidedBy);
            return Result.DONE;
        });
    }

    private Optional<Stored> lockPending(UUID id) {
        return jdbcClient
                .sql("""
                        SELECT topic, message_key, payload, failed_at FROM dead_letters
                        WHERE id = :id AND status = 'PENDING' FOR UPDATE
                        """)
                .param("id", id)
                .query((rs, rowNum) -> new Stored(
                        rs.getString("topic"),
                        rs.getString("message_key"),
                        rs.getString("payload"),
                        JdbcTimestamps.instant(rs, "failed_at")))
                .optional();
    }

    private void resolve(UUID id, Resolution resolution, String decidedBy) {
        jdbcClient
                .sql("""
                        UPDATE dead_letters SET status = :status, resolved_at = :now, resolved_by = :by WHERE id = :id
                        """)
                .param("status", resolution.name())
                .param("now", JdbcTimestamps.toUtc(Instant.now(clock)))
                .param("by", decidedBy)
                .param("id", id)
                .update();
        log.info("Dead letter {} was {} by {}", id, resolution, decidedBy);
    }

    private void send(Stored letter) {
        try {
            kafkaTemplate
                    .send(letter.topic(), letter.key(), letter.payload())
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while sending a dead letter", ex);
        } catch (ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("Kafka did not accept the dead letter", ex);
        }
    }

    private static String text(ConsumerRecord<?, ?> message, String header) {
        Header value = message.headers().lastHeader(header);
        return value == null || value.value() == null ? "" : new String(value.value(), StandardCharsets.UTF_8);
    }

    /** The exception message only names the listener method; the reason is the last cause of the stack trace. */
    private static String rootCause(ConsumerRecord<?, ?> message) {
        return text(message, KafkaHeaders.DLT_EXCEPTION_STACKTRACE)
                .lines()
                .filter(line -> line.startsWith(CAUSED_BY))
                .reduce((first, last) -> last)
                .map(line -> line.substring(CAUSED_BY.length()))
                .orElseGet(() -> text(message, KafkaHeaders.DLT_EXCEPTION_MESSAGE));
    }

    /** PostgreSQL cannot store the NUL character. */
    private static String storable(String text) {
        return text == null ? null : text.replace('\0', '\uFFFD');
    }

    private record Stored(String topic, String key, String payload, Instant failedAt) {}
}
