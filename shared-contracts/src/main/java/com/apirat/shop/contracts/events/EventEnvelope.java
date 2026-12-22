package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Standard Kafka event envelope for transactional outbox messages and idempotent consumers.
 */
public record EventEnvelope<T>(
        UUID eventId,
        String eventType,
        int schemaVersion,
        Instant occurredAt,
        String requestId,
        T payload
) {
}
