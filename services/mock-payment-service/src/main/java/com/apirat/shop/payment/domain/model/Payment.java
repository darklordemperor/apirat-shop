package com.apirat.shop.payment.domain.model;

import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record Payment(
        UUID id,
        UUID checkoutId,
        String customerKeycloakSub,
        BigDecimal amount,
        PaymentStatus status,
        Instant expiresAt
) {

    public Payment charge(SimulatedOutcome outcome, Instant now) {
        if (status != PaymentStatus.PENDING && status != PaymentStatus.PROCESSING) {
            throw new BusinessConflictException("Payment is already " + status);
        }
        if (!now.isBefore(expiresAt)) {
            throw new BusinessConflictException("Payment window has expired");
        }
        return withStatus(outcome.resultingStatus());
    }

    /** Compensation for a cancelled checkout: money already taken is refunded. */
    public Payment cancel() {
        return switch (status) {
            case PENDING, PROCESSING -> withStatus(PaymentStatus.CANCELLED);
            case SUCCEEDED -> withStatus(PaymentStatus.REFUNDED);
            case FAILED, CANCELLED, REFUNDED -> this;
        };
    }

    private Payment withStatus(PaymentStatus newStatus) {
        return new Payment(id, checkoutId, customerKeycloakSub, amount, newStatus, expiresAt);
    }
}
