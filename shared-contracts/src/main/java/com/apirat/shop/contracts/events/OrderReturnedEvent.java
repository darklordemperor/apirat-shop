package com.apirat.shop.contracts.events;

import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * The return of a shipped order was accepted: its amount is refunded and the seller earns nothing from it.
 * Unlike after an {@link OrderCancelledEvent}, its units do not go back on sale: nobody knows in what state they are.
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
