package com.apirat.shop.payment.domain.model;

import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Money owed back for one cancelled order. Unlike a charge, a failed refund stays owed and can be retried.
 */
public record Refund(UUID id, UUID paymentId, UUID orderId, BigDecimal amount, RefundStatus status) {

    public Refund attempt(SimulatedOutcome outcome) {
        if (status == RefundStatus.SUCCEEDED) {
            throw new BusinessConflictException("already-refunded", "Order is already refunded");
        }
        return new Refund(id, paymentId, orderId, amount, switch (outcome) {
            case SUCCESS -> RefundStatus.SUCCEEDED;
            case FAILURE -> RefundStatus.FAILED;
            case TIMEOUT -> RefundStatus.PROCESSING;
        });
    }
}
