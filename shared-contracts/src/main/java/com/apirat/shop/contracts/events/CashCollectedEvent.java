package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by order-service on topic order.cash-collected.v1 when a customer paid the carrier for a parcel. The platform
 * has the money then, as after any other payment: mock-payment-service pays refunds and the seller out of it.
 */
public record CashCollectedEvent(
        UUID orderId, UUID checkoutId, String customerKeycloakSub, BigDecimal amount, Instant collectedAt) {

    public static final String TOPIC = "order.cash-collected.v1";
}
