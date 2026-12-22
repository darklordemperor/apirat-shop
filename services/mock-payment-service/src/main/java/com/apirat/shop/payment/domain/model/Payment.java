package com.apirat.shop.payment.domain.model;

import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code checkoutId} names what is paid for: a checkout or a subscription purchase.
 */
public record Payment(
        UUID id,
        UUID checkoutId,
        String customerKeycloakSub,
        BigDecimal amount,
        BigDecimal refundedAmount,
        PaymentStatus status,
        Instant expiresAt
) {

    public Payment charge(SimulatedOutcome outcome, Instant now) {
        if (status != PaymentStatus.PENDING && status != PaymentStatus.PROCESSING) {
            throw new BusinessConflictException("payment-decided", "Payment is already " + status);
        }
        if (!now.isBefore(expiresAt)) {
            throw new BusinessConflictException("payment-expired", "Payment window has expired");
        }
        return withStatus(outcome.resultingStatus());
    }

    /** Compensation for a cancelled checkout: money already taken is refunded. */
    public Payment cancel() {
        return switch (status) {
            case PENDING, PROCESSING -> withStatus(PaymentStatus.CANCELLED);
            case SUCCEEDED -> refund(amount);
            case FAILED, CANCELLED, PARTIALLY_REFUNDED, REFUNDED -> this;
        };
    }

    /** Pays back part of a completed charge. Nothing changes for an order that coupons made free. */
    public Payment refund(BigDecimal refundAmount) {
        if (refundAmount.signum() == 0) {
            return this;
        }
        BigDecimal total = refundedAmount.add(refundAmount);
        if (status != PaymentStatus.SUCCEEDED && status != PaymentStatus.PARTIALLY_REFUNDED
                || total.compareTo(amount) > 0) {
            throw new IllegalStateException(
                    "Cannot refund %s of payment %s (%s)".formatted(refundAmount, id, status));
        }
        return new Payment(id, checkoutId, customerKeycloakSub, amount, total,
                total.compareTo(amount) == 0 ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED, expiresAt);
    }

    private Payment withStatus(PaymentStatus newStatus) {
        return new Payment(id, checkoutId, customerKeycloakSub, amount, refundedAmount, newStatus, expiresAt);
    }
}
