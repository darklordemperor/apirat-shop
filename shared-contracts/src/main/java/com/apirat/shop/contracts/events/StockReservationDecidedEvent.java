package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by inventory-service on topic inventory.reservation-decided.v1. A reservation is all or nothing.
 */
public record StockReservationDecidedEvent(
        UUID checkoutId,
        boolean reserved,
        Instant decidedAt
) {
    public static final String TOPIC = "inventory.reservation-decided.v1";
}
