package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by mock-payment-service on topic payment.decided.v1 when a checkout charge succeeds or is declined.
 */
public record PaymentDecidedEvent(
        UUID checkoutId,
        UUID paymentId,
        boolean succeeded,
        Instant decidedAt
) {
    public static final String TOPIC = "payment.decided.v1";
}
