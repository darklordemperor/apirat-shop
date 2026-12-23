package com.apirat.shop.contracts.events;

import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * The return of a shipped order, or of a part of it, was accepted: {@code refundAmount} is paid back. The seller earns
 * nothing from what was returned; for the rest an {@link OrderCompletedEvent} follows.
 * Unlike after an {@link OrderCancelledEvent}, the units do not go back on sale before the seller has looked at them,
 * see {@link ReturnRestockedEvent}.
 */
public record OrderReturnedEvent(
        UUID orderId,
        UUID checkoutId,
        BigDecimal refundAmount,
        RefundOutcome simulatedRefundOutcome,
        Boolean refundToWallet,
        Instant returnedAt
) {

    public static final String TOPIC = "order.order-returned.v1";
}
