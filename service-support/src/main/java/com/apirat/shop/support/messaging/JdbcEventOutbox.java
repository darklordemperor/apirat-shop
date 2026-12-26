package com.apirat.shop.support.messaging;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

public class JdbcEventOutbox implements EventOutbox {

    private static final int SCHEMA_VERSION = 1;

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;
    private final EventTraces traces;
    private final OutboxPublisher publisher;

    public JdbcEventOutbox(
            JdbcClient jdbcClient, JsonMapper jsonMapper, EventTraces traces, OutboxPublisher publisher) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
        this.traces = traces;
        this.publisher = publisher;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String topic, String aggregateType, String aggregateId, Instant occurredAt, Object payload) {
        UUID eventId = UUID.randomUUID();
        String requestId = MDC.get("requestId");
        EventEnvelope<Object> envelope =
                new EventEnvelope<>(eventId, topic, SCHEMA_VERSION, occurredAt, requestId, payload);
        jdbcClient
                .sql("""
                        INSERT INTO outbox_events
                            (id, aggregate_type, aggregate_id, event_type, payload, request_id, trace_parent,
                             created_at)
                        VALUES
                            (:id, :aggregateType, :aggregateId, :eventType, CAST(:payload AS JSONB), :requestId,
                             :traceParent, :createdAt)
                        """)
                .param("id", eventId)
                .param("aggregateType", aggregateType)
                .param("aggregateId", aggregateId)
                .param("eventType", topic)
                .param("payload", jsonMapper.writeValueAsString(envelope))
                .param("requestId", requestId)
                .param("traceParent", traces.current())
                .param("createdAt", OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC))
                .update();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                publisher.publishSoon();
            }
        });
    }
}
