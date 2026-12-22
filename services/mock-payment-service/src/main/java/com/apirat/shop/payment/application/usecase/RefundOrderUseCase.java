package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.application.port.RefundRepository;
import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import com.apirat.shop.payment.domain.exception.ResourceNotFoundException;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.Refund;
import com.apirat.shop.payment.domain.model.RefundStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Pays back one cancelled order out of its checkout's payment. The first attempt is automatic;
 * when it fails or times out, the customer can ask again.
 */
public class RefundOrderUseCase {

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public RefundOrderUseCase(
            PaymentRepository payments,
            RefundRepository refunds,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.payments = payments;
        this.refunds = refunds;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onOrderCancelled(UUID eventId, OrderCancelledEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (!processedEvents.markProcessed(eventId, OrderCancelledEvent.TOPIC, now)) {
                return null;
            }
            Payment payment = payments.lockByCheckout(event.checkoutId()).orElseThrow(
                    () -> new IllegalStateException("No payment for cancelled order " + event.orderId()));
            Refund refund = new Refund(
                    UUID.randomUUID(), payment.id(), event.orderId(), event.refundAmount(), RefundStatus.PENDING);
            if (refunds.insert(refund, now)) {
                attempt(payment, refund, eventId.toString(),
                        SimulatedOutcome.valueOf(event.simulatedRefundOutcome().name()), now);
            }
            return null;
        });
    }

    public Refund retry(String customerKeycloakSub, UUID orderId, String idempotencyKey, SimulatedOutcome outcome) {
        return transactions.inTransaction(() -> {
            Payment payment = payments.lockByRefundedOrder(orderId)
                    .filter(found -> found.customerKeycloakSub().equals(customerKeycloakSub))
                    .orElseThrow(() -> new ResourceNotFoundException("Refund not found"));
            Refund refund = refunds.findByOrder(orderId).orElseThrow();
            Optional<SimulatedOutcome> previous = refunds.findAttempt(refund.id(), idempotencyKey);
            if (previous.isPresent()) {
                if (previous.get() != outcome) {
                    throw new BusinessConflictException(
                            "key-reused", "Idempotency-Key was already used for a different request");
                }
                return refund;
            }
            return attempt(payment, refund, idempotencyKey, outcome, Instant.now(clock));
        });
    }

    private Refund attempt(
            Payment payment,
            Refund refund,
            String idempotencyKey,
            SimulatedOutcome outcome,
            Instant now
    ) {
        Refund attempted = refund.attempt(outcome);
        refunds.insertAttempt(refund.id(), idempotencyKey, outcome, now);
        refunds.updateStatus(attempted, now);
        if (attempted.status() == RefundStatus.SUCCEEDED) {
            payments.updateStatus(payment.refund(refund.amount()), now);
        }
        outbox.append(RefundStatusChangedEvent.TOPIC, "order", refund.orderId().toString(), now,
                new RefundStatusChangedEvent(refund.orderId(), refund.id(),
                        RefundStatusChangedEvent.Status.valueOf(attempted.status().name()), now));
        return attempted;
    }
}
