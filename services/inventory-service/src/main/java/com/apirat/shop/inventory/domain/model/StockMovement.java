package com.apirat.shop.inventory.domain.model;

import java.time.Instant;
import java.util.UUID;

/** {@code orderId} is null unless an order was the reason, {@code actorName} unless a person was. */
public record StockMovement(
        UUID variantId,
        MovementReason reason,
        int change,
        int onHandAfter,
        UUID orderId,
        String actorName,
        Instant changedAt
) {
}
