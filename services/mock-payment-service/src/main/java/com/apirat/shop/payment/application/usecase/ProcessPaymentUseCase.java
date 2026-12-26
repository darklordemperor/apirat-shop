package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import com.apirat.shop.payment.domain.exception.ResourceNotFoundException;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.payment.domain.model.WalletEntryKind;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment side of the checkout saga. The amount comes from order-service, never from the browser.
 */
public class ProcessPaymentUseCase {

    private final PaymentRepository payments;
    private final WalletLedger ledger;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ProcessPaymentUseCase(
            PaymentRepository payments,
            WalletLedger ledger,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.payments = payments;
        this.ledger = ledger;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onCheckoutStatusChanged(UUID eventId, CheckoutStatusChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, CheckoutStatusChangedEvent.TOPIC, now)) {
                switch (event.status()) {
                    case PENDING_PAYMENT ->
                        payments.insert(
                                Payment.open(
                                        event.checkoutId(),
                                        event.customerKeycloakSub(),
                                        event.totalAmount(),
                                        event.paymentExpiresAt()),
                                now);
                    case CANCELLED -> cancel(event.checkoutId(), now);
                    case PENDING_STOCK, PAID -> {
                        // Nothing to collect yet, or already collected
                    }
                }
            }
            return null;
        });
    }

    public void onSubscriptionPurchaseChanged(UUID eventId, SubscriptionPurchaseChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, SubscriptionPurchaseChangedEvent.TOPIC, now)) {
                switch (event.status()) {
                    case OPENED -> {
                        Payment payment = Payment.open(
                                event.purchaseId(),
                                event.customerKeycloakSub(),
                                event.amount(),
                                event.paymentExpiresAt());
                        payments.insert(payment, now);
                        if (Boolean.TRUE.equals(event.chargeWallet())) {
                            chargeWithoutTheCustomer(payment, now);
                        }
                    }
                    case CANCELLED -> cancel(event.purchaseId(), now);
                }
            }
            return null;
        });
    }

    public Payment getPayment(String customerKeycloakSub, UUID checkoutId) {
        return requireOwned(payments.findByCheckout(checkoutId), customerKeycloakSub);
    }

    public Payment charge(
            String customerKeycloakSub, UUID checkoutId, String idempotencyKey, SimulatedOutcome outcome) {
        return transactions.inTransaction(() -> {
            Payment payment = requireOwned(payments.lockByCheckout(checkoutId), customerKeycloakSub);
            Optional<SimulatedOutcome> previous = payments.findAttempt(payment.id(), idempotencyKey);
            if (previous.isPresent()) {
                if (previous.get() != outcome || payment.fromWallet()) {
                    throw new BusinessConflictException(
                            "key-reused", "Idempotency-Key was already used for a different request");
                }
                return payment;
            }

            Instant now = Instant.now(clock);
            Payment charged = payment.charge(outcome, now);
            payments.insertAttempt(payment.id(), idempotencyKey, outcome, now);
            payments.updateStatus(charged, now);
            if (outcome != SimulatedOutcome.TIMEOUT) {
                announceDecision(payment, outcome == SimulatedOutcome.SUCCESS, now);
            }
            return charged;
        });
    }

    /** Without enough money nothing changes: the customer can add some, or pay in another way. */
    public Payment chargeFromWallet(String customerKeycloakSub, UUID checkoutId, String idempotencyKey) {
        return transactions.inTransaction(() -> {
            Payment payment = requireOwned(payments.lockByCheckout(checkoutId), customerKeycloakSub);
            if (payments.findAttempt(payment.id(), idempotencyKey).isPresent()) {
                if (!payment.fromWallet()) {
                    throw new BusinessConflictException(
                            "key-reused", "Idempotency-Key was already used for a different request");
                }
                return payment;
            }

            Instant now = Instant.now(clock);
            Payment charged = payment.chargeFromWallet(now);
            ledger.addToCustomer(
                    customerKeycloakSub,
                    WalletEntryKind.PAYMENT,
                    checkoutId,
                    payment.amount().negate(),
                    now);
            payments.insertAttempt(payment.id(), idempotencyKey, SimulatedOutcome.SUCCESS, now);
            payments.updateStatus(charged, now);
            announceDecision(payment, true, now);
            return charged;
        });
    }

    /** Nobody is there to try another way, so it is decided at once. */
    private void chargeWithoutTheCustomer(Payment payment, Instant now) {
        boolean paid = now.isBefore(payment.expiresAt())
                && ledger.takeFromCustomer(payment.customerKeycloakSub(), payment.checkoutId(), payment.amount(), now);
        payments.updateStatus(paid ? payment.chargeFromWallet(now) : payment.cancel(), now);
        announceDecision(payment, paid, now);
    }

    private void cancel(UUID checkoutId, Instant now) {
        payments.lockByCheckout(checkoutId).ifPresent(payment -> {
            Payment cancelled = payment.cancel();
            payments.updateStatus(cancelled, now);
            if (payment.fromWallet()) {
                ledger.addToCustomer(
                        payment.customerKeycloakSub(),
                        WalletEntryKind.REFUND,
                        checkoutId,
                        cancelled.refundedAmount().subtract(payment.refundedAmount()),
                        now);
            }
        });
    }

    private void announceDecision(Payment payment, boolean succeeded, Instant now) {
        outbox.append(
                PaymentDecidedEvent.TOPIC,
                "checkout",
                payment.checkoutId().toString(),
                now,
                new PaymentDecidedEvent(payment.checkoutId(), payment.id(), succeeded, now));
    }

    private static Payment requireOwned(Optional<Payment> payment, String customerKeycloakSub) {
        return payment.filter(found -> found.customerKeycloakSub().equals(customerKeycloakSub))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
    }
}
