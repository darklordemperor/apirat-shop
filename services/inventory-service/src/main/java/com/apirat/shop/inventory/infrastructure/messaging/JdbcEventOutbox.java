package com.apirat.shop.inventory.infrastructure.messaging;

import com.apirat.shop.inventory.application.port.EventOutbox;
import com.apirat.shop.contracts.events.EventEnvelope;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

@Component
public class JdbcEventOutbox implements EventOutbox {

    private static final int SCHEMA_VERSION = 1;

    private final JdbcClient jdbcClient;
    private final JsonMapper jsonMapper;

    public JdbcEventOutbox(JdbcClient jdbcClient, JsonMapper jsonMapper) {
        this.jdbcClient = jdbcClient;
        this.jsonMapper = jsonMapper;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(String topic, String aggregateType, String aggregateId, Instant occurredAt, Object payload) {
        UUID eventId = UUID.randomUUID();
        String requestId = MDC.get("requestId");
        EventEnvelope<Object> envelope =
                new EventEnvelope<>(eventId, topic, SCHEMA_VERSION, occurredAt, requestId, payload);
        jdbcClient.sql("""
                        INSERT INTO outbox_events
                            (id, aggregate_type, aggregate_id, event_type, payload, request_id, created_at)
                        VALUES
                            (:id, :aggregateType, :aggregateId, :eventType, CAST(:payload AS JSONB), :requestId, :createdAt)
                        """)
                .param("id", eventId)
                .param("aggregateType", aggregateType)
                .param("aggregateId", aggregateId)
                .param("eventType", topic)
                .param("payload", jsonMapper.writeValueAsString(envelope))
                .param("requestId", requestId)
                .param("createdAt", OffsetDateTime.ofInstant(occurredAt, ZoneOffset.UTC))
                .update();
    }
}
