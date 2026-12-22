package com.apirat.shop.payment.application.port;

import com.apirat.shop.payment.domain.model.Refund;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Refunds are guarded by the lock on their payment.
 */
public interface RefundRepository {

    /** Returns false when the order already has a refund. */
    boolean insert(Refund refund, Instant createdAt);

    Optional<Refund> findByOrder(UUID orderId);

    /** The orders whose refund should be tried again by now, longest waiting first. */
    List<UUID> findOrdersToRetry(Instant now, int limit);

    /** Stores the status and when to try again. */
    void updateStatus(Refund refund, Instant updatedAt);

    Optional<SimulatedOutcome> findAttempt(UUID refundId, String idempotencyKey);

    void insertAttempt(UUID refundId, String idempotencyKey, SimulatedOutcome outcome, Instant createdAt);
}
