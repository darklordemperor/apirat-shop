package com.apirat.shop.support.messaging;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * Deletes events that are no longer needed: published outbox rows, and the ids of consumed events once Kafka
 * cannot deliver them again, and decided dead letters. Unpublished rows and undecided dead letters are never deleted.
 */
public class EventHistoryCleanup {

    private static final Logger log = LoggerFactory.getLogger(EventHistoryCleanup.class);
    /** Small enough that no statement holds many row locks. */
    private static final int BATCH_SIZE = 1000;

    private final JdbcClient jdbcClient;
    private final Clock clock;
    private final Duration keepPublished;
    private final Duration keepProcessed;

    public EventHistoryCleanup(JdbcClient jdbcClient, Clock clock, Duration keepPublished, Duration keepProcessed) {
        this.jdbcClient = jdbcClient;
        this.clock = clock;
        this.keepPublished = keepPublished;
        this.keepProcessed = keepProcessed;
    }

    @Scheduled(
            initialDelayString = "${app.event-history.initial-delay:1m}",
            fixedDelayString = "${app.event-history.cleanup-interval:1h}")
    public void deleteOld() {
        Instant now = Instant.now(clock);
        int published = deleteInBatches("""
                DELETE FROM outbox_events WHERE id IN (
                    SELECT id FROM outbox_events WHERE published_at < :before
                    LIMIT :limit FOR UPDATE SKIP LOCKED)
                """, now.minus(keepPublished));
        int processed = deleteInBatches("""
                DELETE FROM processed_events WHERE event_id IN (
                    SELECT event_id FROM processed_events WHERE processed_at < :before
                    LIMIT :limit FOR UPDATE SKIP LOCKED)
                """, now.minus(keepProcessed));
        int resolved = deleteInBatches("""
                DELETE FROM dead_letters WHERE id IN (
                    SELECT id FROM dead_letters WHERE resolved_at < :before
                    LIMIT :limit FOR UPDATE SKIP LOCKED)
                """, now.minus(keepProcessed));
        if (published + processed + resolved > 0) {
            log.info("Deleted old events: {} published, {} processed, {} dead letters", published, processed, resolved);
        }
    }

    private int deleteInBatches(String sql, Instant before) {
        int total = 0;
        int deleted;
        do {
            deleted = jdbcClient
                    .sql(sql)
                    .param("before", JdbcTimestamps.toUtc(before))
                    .param("limit", BATCH_SIZE)
                    .update();
            total += deleted;
        } while (deleted == BATCH_SIZE);
        return total;
    }
}
