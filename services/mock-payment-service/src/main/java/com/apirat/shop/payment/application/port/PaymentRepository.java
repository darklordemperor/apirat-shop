package com.apirat.shop.payment.application.port;

import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository {

    /** Does nothing when the checkout already has a payment. */
    void insert(Payment payment, Instant createdAt);

    Optional<Payment> findByCheckout(UUID checkoutId);

    /** Same as {@link #findByCheckout} but locks the payment until the transaction ends. */
    Optional<Payment> lockByCheckout(UUID checkoutId);

    /** Locks the payment that the refund of this order belongs to. */
    Optional<Payment> lockByRefundedOrder(UUID orderId);

    /** Stores the status, the refunded amount and whether the wallet paid. */
    void updateStatus(Payment payment, Instant updatedAt);

    Optional<SimulatedOutcome> findAttempt(UUID paymentId, String idempotencyKey);

    void insertAttempt(UUID paymentId, String idempotencyKey, SimulatedOutcome outcome, Instant createdAt);
}
