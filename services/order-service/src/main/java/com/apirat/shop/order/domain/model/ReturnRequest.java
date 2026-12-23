package com.apirat.shop.order.domain.model;

import java.time.Instant;

/**
 * Why a customer wants to return an order. {@code refusal} is the answer of a seller who does not agree, and
 * {@code decision} that of the admin who then decided; both are null until then.
 */
public record ReturnRequest(
        String reason,
        boolean refundToWallet,
        String simulatedRefundOutcome,
        String refusal,
        String decision,
        Instant requestedAt
) {
}
