package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * What a customer wants to return, and why. {@code itemsAmount} is the price of these items before discounts, and
 * {@code refundAmount} what the customer gets back for them, besides the {@code pointsBack}. {@code refusal} is the answer of a seller who does not
 * agree, and {@code decision} that of the admin who then decided; both are null until then. {@code restockedAt} is when
 * the seller said which units can be sold again.
 */
public record ReturnRequest(
        String reason,
        boolean refundToWallet,
        String simulatedRefundOutcome,
        String refusal,
        String decision,
        Instant requestedAt,
        List<ReturnItem> items,
        BigDecimal itemsAmount,
        BigDecimal refundAmount,
        int pointsBack,
        Instant restockedAt,
        Shipment shipment) {

    ReturnRequest withItems(List<ReturnItem> newItems) {
        return new ReturnRequest(
                reason,
                refundToWallet,
                simulatedRefundOutcome,
                refusal,
                decision,
                requestedAt,
                newItems,
                itemsAmount,
                refundAmount,
                pointsBack,
                restockedAt,
                shipment);
    }
}
