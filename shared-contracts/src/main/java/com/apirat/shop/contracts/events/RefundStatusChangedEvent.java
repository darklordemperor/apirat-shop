package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by mock-payment-service after every attempt to refund one cancelled order.
 */
public record RefundStatusChangedEvent(
        UUID orderId,
        UUID refundId,
        Status status,
        Instant changedAt
) {

    public static final String TOPIC = "payment.refund-status-changed.v1";

    public enum Status {
        /** The provider did not answer; the refund can be tried again. */
        PROCESSING,
        SUCCEEDED,
        FAILED
    }
}
