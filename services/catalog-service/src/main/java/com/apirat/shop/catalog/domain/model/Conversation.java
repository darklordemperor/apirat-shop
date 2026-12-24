package com.apirat.shop.catalog.domain.model;

import java.util.UUID;

/** What a customer and a shop write to each other, until an admin closes it. {@code customerName} is what the customer was called at last. */
public record Conversation(
        UUID id,
        UUID shopId,
        String customerKeycloakSub,
        String customerName,
        long customerReadId,
        long shopReadId,
        boolean closed
) {
}
