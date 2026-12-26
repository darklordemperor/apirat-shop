package com.apirat.shop.payment.domain.model;

import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * {@code checkoutId} names what is paid for: a checkout or a subscription purchase. {@code fromWallet} is true when
 * the money came from the wallet of the customer, which is then also where refunds go.
 */
public record Payment(
        UUID id,
        UUID checkoutId,
        String customerKeycloakSub,
        BigDecimal amount,
        BigDecimal refundedAmount,
        PaymentStatus status,
        Instant expiresAt,
        boolean fromWallet) {

    public static Payment open(UUID checkoutId, String customerKeycloakSub, BigDecimal amount, Instant expiresAt) {
        return new Payment(
                UUID.randomUUID(),
                checkoutId,
                customerKeycloakSub,
                amount,
                BigDecimal.ZERO,
                PaymentStatus.PENDING,
                expiresAt,
                false);
    }

    /** Of a checkout that is paid on delivery. Nothing is collected yet. */
    public static Payment inCash(UUID checkoutId, String customerKeycloakSub, Instant now) {
        return new Payment(
                UUID.randomUUID(),
                checkoutId,
                customerKeycloakSub,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                PaymentStatus.SUCCEEDED,
                now,
                false);
    }

    /** One more parcel was paid. What was refunded before stays refunded. */
    public Payment addCash(BigDecimal cash) {
        BigDecimal total = amount.add(cash);
        PaymentStatus newStatus = PaymentStatus.PARTIALLY_REFUNDED;
        if (refundedAmount.signum() == 0) {
            newStatus = PaymentStatus.SUCCEEDED;
        } else if (refundedAmount.compareTo(total) == 0) {
            newStatus = PaymentStatus.REFUNDED;
        }
        return new Payment(
                id, checkoutId, customerKeycloakSub, total, refundedAmount, newStatus, expiresAt, fromWallet);
    }

    public Payment charge(SimulatedOutcome outcome, Instant now) {
        if (status != PaymentStatus.PENDING && status != PaymentStatus.PROCESSING) {
            throw new BusinessConflictException("payment-decided", "Payment is already " + status);
        }
        if (!now.isBefore(expiresAt)) {
            throw new BusinessConflictException("payment-expired", "Payment window has expired");
        }
        return withStatus(outcome.resultingStatus());
    }

    public Payment chargeFromWallet(Instant now) {
        Payment charged = charge(SimulatedOutcome.SUCCESS, now);
        return new Payment(
                charged.id,
                charged.checkoutId,
                charged.customerKeycloakSub,
                charged.amount,
                charged.refundedAmount,
                charged.status,
                charged.expiresAt,
                true);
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
            throw new IllegalStateException("Cannot refund %s of payment %s (%s)".formatted(refundAmount, id, status));
        }
        return new Payment(
                id,
                checkoutId,
                customerKeycloakSub,
                amount,
                total,
                total.compareTo(amount) == 0 ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED,
                expiresAt,
                fromWallet);
    }

    private Payment withStatus(PaymentStatus newStatus) {
        return new Payment(
                id, checkoutId, customerKeycloakSub, amount, refundedAmount, newStatus, expiresAt, fromWallet);
    }
}
