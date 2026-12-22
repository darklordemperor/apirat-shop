package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by order-service on topic order.order-completed.v1 when an order can no longer be cancelled or returned.
 * mock-payment-service then pays {@code sellerAmount} to the seller; the commission is already taken off.
 */
public record OrderCompletedEvent(
        UUID orderId,
        String sellerKeycloakSub,
        BigDecimal sellerAmount,
        BigDecimal commission,
        Instant completedAt
) {

    public static final String TOPIC = "order.order-completed.v1";
}
