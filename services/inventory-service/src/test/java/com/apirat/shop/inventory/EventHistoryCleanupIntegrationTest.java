package com.apirat.shop.inventory;

import static org.assertj.core.api.Assertions.assertThat;

import com.apirat.shop.support.messaging.EventHistoryCleanup;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

/** The job is shared by all services; this one stands for them. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(InventoryServiceTestConfiguration.class)
class EventHistoryCleanupIntegrationTest {

    @Autowired
    private JdbcClient jdbcClient;

    @Autowired
    private EventHistoryCleanup cleanup;

    @Test
    void deletesOnlyPublishedEventsAndConsumedIdsThatAreOldEnough() {
        // More than one batch
        insertOutbox("old", 1001, "now() - interval '7 days 1 minute'");
        insertOutbox("recent", 2, "now() - interval '6 days 23 hours'");
        insertOutbox("waiting", 3, "NULL");
        insertProcessed("old", 1001, "30 days 1 minute");
        insertProcessed("recent", 2, "29 days 23 hours");

        cleanup.deleteOld();

        assertThat(count("outbox_events", "aggregate_type = 'cleanup-old'")).isZero();
        assertThat(count("outbox_events", "aggregate_type = 'cleanup-recent'")).isEqualTo(2);
        assertThat(count("outbox_events", "aggregate_type = 'cleanup-waiting'")).isEqualTo(3);
        assertThat(count("processed_events", "event_type = 'cleanup-old'")).isZero();
        assertThat(count("processed_events", "event_type = 'cleanup-recent'")).isEqualTo(2);
    }

    private void insertOutbox(String name, int rows, String publishedAt) {
        jdbcClient
                .sql("""
                        INSERT INTO outbox_events
                            (id, aggregate_type, aggregate_id, event_type, payload, created_at, published_at)
                        SELECT gen_random_uuid(), 'cleanup-' || :name, 'x', 'cleanup-test', '{}',
                               now() - interval '40 days', %s
                        FROM generate_series(1, :rows)
                        """.formatted(publishedAt))
                .param("name", name)
                .param("rows", rows)
                .update();
    }

    private void insertProcessed(String name, int rows, String age) {
        jdbcClient
                .sql("""
                        INSERT INTO processed_events (event_id, event_type, processed_at)
                        SELECT gen_random_uuid(), 'cleanup-' || :name, now() - CAST(:age AS INTERVAL)
                        FROM generate_series(1, :rows)
                        """)
                .param("name", name)
                .param("age", age)
                .param("rows", rows)
                .update();
    }

    private long count(String table, String where) {
        return jdbcClient
                .sql("SELECT count(*) FROM " + table + " WHERE " + where)
                .query(Long.class)
                .single();
    }
}
