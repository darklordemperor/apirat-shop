package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One already paid order was cancelled: its units go back on sale and its amount is refunded.
 * A checkout cancelled before payment is reported by {@link CheckoutStatusChangedEvent} instead.
 * {@code refundAmount} is null when nothing was paid, because the customer wanted to pay on delivery.
 * {@code refundToWallet} is null, which means no, in events from before there were wallets.
 */
public record OrderCancelledEvent(
        UUID orderId,
        UUID checkoutId,
        BigDecimal refundAmount,
        List<Item> items,
        RefundOutcome simulatedRefundOutcome,
        Boolean refundToWallet,
        Instant cancelledAt) {

    public static final String TOPIC = "order.order-cancelled.v1";

    public record Item(UUID variantId, int quantity) {}

    /** Result the mock payment provider is told to simulate. */
    public enum RefundOutcome {
        SUCCESS,
        FAILURE,
        TIMEOUT
    }
}
