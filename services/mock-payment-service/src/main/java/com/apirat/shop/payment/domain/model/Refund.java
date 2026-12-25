package com.apirat.shop.payment.domain.model;

import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Money owed back for one cancelled order. Unlike a charge, a failed refund stays owed and is tried again.
 * {@code toWallet} says whether it goes to the wallet of the customer or back the way it was paid.
 * {@code nextRetryAt} is null when it succeeded and when the automatic retries are used up.
 */
public record Refund(
        UUID id,
        UUID paymentId,
        UUID orderId,
        BigDecimal amount,
        boolean toWallet,
        RefundStatus status,
        int automaticRetries,
        Instant nextRetryAt) {
    /** How long to wait before each automatic retry. */
    private static final List<Duration> RETRY_DELAYS = List.of(
            Duration.ofMinutes(1),
            Duration.ofMinutes(5),
            Duration.ofMinutes(30),
            Duration.ofHours(2),
            Duration.ofHours(12));

    public static Refund owed(UUID paymentId, UUID orderId, BigDecimal amount, boolean toWallet) {
        return new Refund(UUID.randomUUID(), paymentId, orderId, amount, toWallet, RefundStatus.PENDING, 0, null);
    }

    public Refund attempt(SimulatedOutcome outcome, Instant now) {
        return attempt(outcome, automaticRetries, now);
    }

    public Refund retryAutomatically(SimulatedOutcome outcome, Instant now) {
        return attempt(outcome, automaticRetries + 1, now);
    }

    private Refund attempt(SimulatedOutcome outcome, int retries, Instant now) {
        if (status == RefundStatus.SUCCEEDED) {
            throw new BusinessConflictException("already-refunded", "Order is already refunded");
        }
        RefundStatus result = switch (outcome) {
            case SUCCESS -> RefundStatus.SUCCEEDED;
            case FAILURE -> RefundStatus.FAILED;
            case TIMEOUT -> RefundStatus.PROCESSING;
        };
        boolean retry = result != RefundStatus.SUCCEEDED && retries < RETRY_DELAYS.size();
        return new Refund(
                id,
                paymentId,
                orderId,
                amount,
                toWallet,
                result,
                retries,
                retry ? now.plus(RETRY_DELAYS.get(retries)) : null);
    }
}
