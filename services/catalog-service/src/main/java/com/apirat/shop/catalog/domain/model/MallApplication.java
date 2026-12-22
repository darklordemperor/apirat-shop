package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * A shop's request to join Apirat Mall. {@code statement} says why it belongs there.
 */
public record MallApplication(
        UUID id,
        UUID shopId,
        String statement,
        MallApplicationStatus status,
        String decisionReason,
        Instant decidedAt,
        Instant createdAt
) {

    public static MallApplication submit(UUID shopId, String statement, Instant now) {
        return new MallApplication(
                UUID.randomUUID(), shopId, statement.strip(), MallApplicationStatus.PENDING, null, null, now);
    }
}
