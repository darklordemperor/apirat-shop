package com.apirat.shop.support.messaging;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.support.port.ProcessedEvents;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;

public class JdbcProcessedEvents implements ProcessedEvents {

    private final JdbcClient jdbcClient;

    public JdbcProcessedEvents(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean markProcessed(UUID eventId, String eventType, Instant processedAt) {
        return jdbcClient
                        .sql("""
                        INSERT INTO processed_events (event_id, event_type, processed_at)
                        VALUES (:eventId, :eventType, :processedAt)
                        ON CONFLICT (event_id) DO NOTHING
                        """)
                        .param("eventId", eventId)
                        .param("eventType", eventType)
                        .param("processedAt", JdbcTimestamps.toUtc(processedAt))
                        .update()
                == 1;
    }
}
