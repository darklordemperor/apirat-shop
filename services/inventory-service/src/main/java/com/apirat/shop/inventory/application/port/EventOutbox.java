package com.apirat.shop.inventory.application.port;

import java.time.Instant;

/**
 * Transactional outbox: must be called inside the transaction that changes the aggregate.
 */
public interface EventOutbox {

    void append(String topic, String aggregateType, String aggregateId, Instant occurredAt, Object payload);
}
