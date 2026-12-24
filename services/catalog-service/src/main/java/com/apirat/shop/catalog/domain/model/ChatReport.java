package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.UUID;

/** One side of a conversation asks an admin to look at it. Later messages than {@code untilMessageId} stay private. */
public record ChatReport(
        UUID id,
        UUID conversationId,
        String shopName,
        String customerName,
        boolean byShop,
        String reason,
        long untilMessageId,
        Instant createdAt
) {
}
