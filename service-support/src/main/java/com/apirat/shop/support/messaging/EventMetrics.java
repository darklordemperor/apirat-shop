package com.apirat.shop.support.messaging;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.jdbc.core.simple.JdbcClient;

/** Read from the database whenever the metrics are collected; every query uses a partial index. */
public class EventMetrics implements MeterBinder {

    private final JdbcClient jdbcClient;

    public EventMetrics(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder(
                        "apirat.outbox.pending",
                        () -> query("SELECT count(*) FROM outbox_events WHERE published_at IS NULL"))
                .description("Events that are not in Kafka yet")
                .register(registry);
        Gauge.builder("apirat.outbox.oldest.age", () -> query("""
                        SELECT coalesce(extract(EPOCH FROM now() - min(created_at)), 0)
                        FROM outbox_events WHERE published_at IS NULL
                        """))
                .description("Age of the oldest event that is not in Kafka yet")
                .baseUnit("seconds")
                .register(registry);
        Gauge.builder(
                        "apirat.dead.letters.pending",
                        () -> query("SELECT count(*) FROM dead_letters WHERE status = 'PENDING'"))
                .description("Events that failed and wait for a decision")
                .register(registry);
    }

    private double query(String sql) {
        return jdbcClient.sql(sql).query(Double.class).single();
    }
}
