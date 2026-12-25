package com.apirat.shop.payment.infrastructure.config;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Read from the database whenever the metrics are collected; every query uses a partial index. */
@Component
public class PaymentMetrics implements MeterBinder {

    private final JdbcClient jdbcClient;

    public PaymentMetrics(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder(
                        "apirat.refunds.given.up",
                        () -> jdbcClient.sql("""
                        SELECT count(*) FROM refunds WHERE status <> 'SUCCEEDED' AND next_retry_at IS NULL
                        """).query(Double.class).single())
                .description("Refunds that are still owed after the last automatic retry")
                .register(registry);
    }
}
