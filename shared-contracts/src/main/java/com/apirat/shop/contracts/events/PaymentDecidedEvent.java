package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by mock-payment-service on topic payment.decided.v1 when a charge succeeds or is declined.
 * {@code checkoutId} names what was paid for: a checkout, or a subscription purchase of user-service. Consumers
 * ignore ids they do not know.
 */
public record PaymentDecidedEvent(
        UUID checkoutId,
        UUID paymentId,
        boolean succeeded,
        Instant decidedAt
) {
    public static final String TOPIC = "payment.decided.v1";
}
