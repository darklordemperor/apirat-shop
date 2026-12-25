package com.apirat.shop.support.books;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.support.port.BookDifferences;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcBookDifferences implements BookDifferences, MeterBinder {

    private static final int LIST_LIMIT = 200;

    private final JdbcClient jdbcClient;
    private final Clock clock;

    public JdbcBookDifferences(JdbcClient jdbcClient, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.clock = clock;
    }

    public record StoredDifference(
            UUID id, UUID checkoutId, String kind, UUID referenceId, String expected, String found, Instant foundAt) {}

    @Override
    public void replace(Collection<UUID> checkoutIds, List<Difference> found, Instant now) {
        jdbcClient.sql("""
                        INSERT INTO book_checks (id, last_checked_at) VALUES (1, :now)
                        ON CONFLICT (id) DO UPDATE SET last_checked_at = excluded.last_checked_at
                        """).param("now", JdbcTimestamps.toUtc(now)).update();
        if (checkoutIds.isEmpty()) {
            return;
        }
        found.forEach(difference -> save(difference, now));
        jdbcClient
                .sql("DELETE FROM book_differences WHERE checkout_id IN (:ids) AND last_seen_at < :now")
                .param("ids", checkoutIds)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    private void save(Difference difference, Instant now) {
        jdbcClient
                .sql("""
                        INSERT INTO book_differences AS d
                            (id, checkout_id, kind, reference_id, expected, found, found_at, last_seen_at)
                        VALUES (:id, :checkoutId, :kind, :referenceId, :expected, :found, :now, :now)
                        ON CONFLICT (checkout_id, kind, reference_id) DO UPDATE
                        SET last_seen_at = excluded.last_seen_at,
                            settled_at = CASE WHEN (d.expected, d.found) IS NOT DISTINCT FROM
                                (excluded.expected, excluded.found) THEN d.settled_at END,
                            expected = excluded.expected, found = excluded.found
                        """)
                .param("id", UUID.randomUUID())
                .param("checkoutId", difference.checkoutId())
                .param("kind", difference.kind())
                .param("referenceId", difference.referenceId())
                .param("expected", difference.expected())
                .param("found", difference.found())
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    /** Oldest first. */
    public List<StoredDifference> findOpen() {
        return jdbcClient
                .sql("""
                        SELECT id, checkout_id, kind, reference_id, expected, found, found_at FROM book_differences
                        WHERE settled_at IS NULL ORDER BY found_at, id LIMIT :limit
                        """)
                .param("limit", LIST_LIMIT)
                .query((rs, rowNum) -> new StoredDifference(
                        rs.getObject("id", UUID.class),
                        rs.getObject("checkout_id", UUID.class),
                        rs.getString("kind"),
                        rs.getObject("reference_id", UUID.class),
                        rs.getString("expected"),
                        rs.getString("found"),
                        JdbcTimestamps.instant(rs, "found_at")))
                .list();
    }

    /** False when it is gone or already settled. */
    public boolean settle(UUID id, String settledBy, String note) {
        return jdbcClient
                        .sql("""
                        UPDATE book_differences SET settled_at = :now, settled_by = :by, note = :note
                        WHERE id = :id AND settled_at IS NULL
                        """)
                        .param("now", JdbcTimestamps.toUtc(Instant.now(clock)))
                        .param("by", settledBy)
                        .param("note", note)
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder(
                        "apirat.books.differences",
                        () -> number("SELECT count(*) FROM book_differences WHERE settled_at IS NULL"))
                .description("Records that differ from those of order-service and wait for an admin")
                .register(registry);
        // Zero before the first time, which is no reason to worry
        Gauge.builder("apirat.books.last.check.age", () -> number("""
                        SELECT coalesce(max(extract(EPOCH FROM now() - last_checked_at)), 0) FROM book_checks
                        """))
                .description("Time since the records were compared")
                .baseUnit("seconds")
                .register(registry);
    }

    private double number(String sql) {
        return jdbcClient.sql(sql).query(Double.class).single();
    }
}
