package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.application.port.RefundRepository;
import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import com.apirat.shop.payment.domain.exception.ResourceNotFoundException;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.Refund;
import com.apirat.shop.payment.domain.model.RefundStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.payment.domain.model.WalletEntryKind;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Pays back one cancelled or returned order out of its checkout's payment. When the first attempt fails or times out, it is
 * tried again later, and the customer can ask for it sooner.
 */
public class RefundOrderUseCase {

    private static final int RETRY_BATCH = 50;

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final CollectCashUseCase cash;
    private final WalletLedger ledger;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public RefundOrderUseCase(
            PaymentRepository payments,
            RefundRepository refunds,
            CollectCashUseCase cash,
            WalletLedger ledger,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.payments = payments;
        this.refunds = refunds;
        this.cash = cash;
        this.ledger = ledger;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onOrderCancelled(UUID eventId, OrderCancelledEvent event) {
        refund(
                eventId,
                OrderCancelledEvent.TOPIC,
                null,
                event.checkoutId(),
                event.orderId(),
                event.refundAmount(),
                event.refundToWallet(),
                event.simulatedRefundOutcome());
    }

    public void onOrderReturned(UUID eventId, OrderReturnedEvent event) {
        refund(
                eventId,
                OrderReturnedEvent.TOPIC,
                event.cash(),
                event.checkoutId(),
                event.orderId(),
                event.refundAmount(),
                event.refundToWallet(),
                event.simulatedRefundOutcome());
    }

    private void refund(
            UUID eventId,
            String topic,
            CashCollectedEvent paidInCash,
            UUID checkoutId,
            UUID orderId,
            BigDecimal amount,
            Boolean refundToWallet,
            RefundOutcome simulatedOutcome) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            // Without an amount nothing was paid
            if (!processedEvents.markProcessed(eventId, topic, now) || amount == null) {
                return null;
            }
            if (paidInCash != null) {
                cash.collect(paidInCash, now);
            }
            Payment payment = payments.lockByCheckout(checkoutId)
                    .orElseThrow(() -> new IllegalStateException("No payment for the order to refund " + orderId));
            boolean toWallet = payment.fromWallet() || Boolean.TRUE.equals(refundToWallet);
            Refund refund = Refund.owed(payment.id(), orderId, amount, toWallet);
            if (refunds.insert(refund, now)) {
                // Only the bank can fail or stay silent
                SimulatedOutcome outcome =
                        toWallet ? SimulatedOutcome.SUCCESS : SimulatedOutcome.valueOf(simulatedOutcome.name());
                record(payment, refund.attempt(outcome, now), eventId.toString(), outcome, now);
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
            Instant now = Instant.now(clock);
            return record(payment, refund.attempt(outcome, now), idempotencyKey, outcome, now);
        });
    }

    /** Tries the refunds again whose time has come, each in its own transaction. Returns how many. */
    public int retryDue(SimulatedOutcome outcome) {
        int retried = 0;
        for (UUID orderId : refunds.findOrdersToRetry(Instant.now(clock), RETRY_BATCH)) {
            if (transactions.inTransaction(() -> retryIfDue(orderId, outcome))) {
                retried++;
            }
        }
        return retried;
    }

    private boolean retryIfDue(UUID orderId, SimulatedOutcome outcome) {
        Payment payment = payments.lockByRefundedOrder(orderId).orElseThrow();
        Refund refund = refunds.findByOrder(orderId).orElseThrow();
        Instant now = Instant.now(clock);
        // The customer or another instance may have been faster
        if (refund.nextRetryAt() == null || refund.nextRetryAt().isAfter(now)) {
            return false;
        }
        Refund attempted = refund.retryAutomatically(outcome, now);
        record(payment, attempted, "automatic-" + attempted.automaticRetries(), outcome, now);
        return true;
    }

    private Refund record(
            Payment payment, Refund attempted, String idempotencyKey, SimulatedOutcome outcome, Instant now) {
        refunds.insertAttempt(attempted.id(), idempotencyKey, outcome, now);
        refunds.updateStatus(attempted, now);
        if (attempted.status() == RefundStatus.SUCCEEDED) {
            payments.updateStatus(payment.refund(attempted.amount()), now);
            if (attempted.toWallet()) {
                ledger.addToCustomer(
                        payment.customerKeycloakSub(),
                        WalletEntryKind.REFUND,
                        attempted.orderId(),
                        attempted.amount(),
                        now);
            }
        }
        outbox.append(
                RefundStatusChangedEvent.TOPIC,
                "order",
                attempted.orderId().toString(),
                now,
                new RefundStatusChangedEvent(
                        attempted.orderId(),
                        attempted.id(),
                        RefundStatusChangedEvent.Status.valueOf(
                                attempted.status().name()),
                        now));
        return attempted;
    }
}
