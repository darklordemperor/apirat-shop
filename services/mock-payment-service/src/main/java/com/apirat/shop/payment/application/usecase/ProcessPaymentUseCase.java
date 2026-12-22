package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.domain.exception.BusinessConflictException;
import com.apirat.shop.payment.domain.exception.ResourceNotFoundException;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Payment side of the checkout saga. The amount comes from order-service, never from the browser.
 */
public class ProcessPaymentUseCase {

    private final PaymentRepository payments;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ProcessPaymentUseCase(
            PaymentRepository payments,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.payments = payments;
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
                    case PENDING_PAYMENT -> payments.insert(new Payment(
                            UUID.randomUUID(), event.checkoutId(), event.customerKeycloakSub(), event.totalAmount(),
                            BigDecimal.ZERO, PaymentStatus.PENDING, event.paymentExpiresAt()), now);
                    case CANCELLED -> payments.lockByCheckout(event.checkoutId())
                            .ifPresent(payment -> payments.updateStatus(payment.cancel(), now));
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
                    case OPENED -> payments.insert(new Payment(
                            UUID.randomUUID(), event.purchaseId(), event.customerKeycloakSub(), event.amount(),
                            BigDecimal.ZERO, PaymentStatus.PENDING, event.paymentExpiresAt()), now);
                    case CANCELLED -> payments.lockByCheckout(event.purchaseId())
                            .ifPresent(payment -> payments.updateStatus(payment.cancel(), now));
                }
            }
            return null;
        });
    }

    public Payment getPayment(String customerKeycloakSub, UUID checkoutId) {
        return requireOwned(payments.findByCheckout(checkoutId), customerKeycloakSub);
    }

    public Payment charge(
            String customerKeycloakSub,
            UUID checkoutId,
            String idempotencyKey,
            SimulatedOutcome outcome
    ) {
        return transactions.inTransaction(() -> {
            Payment payment = requireOwned(payments.lockByCheckout(checkoutId), customerKeycloakSub);
            Optional<SimulatedOutcome> previous = payments.findAttempt(payment.id(), idempotencyKey);
            if (previous.isPresent()) {
                if (previous.get() != outcome) {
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
                outbox.append(PaymentDecidedEvent.TOPIC, "checkout", checkoutId.toString(), now,
                        new PaymentDecidedEvent(
                                checkoutId, payment.id(), outcome == SimulatedOutcome.SUCCESS, now));
            }
            return charged;
        });
    }

    private static Payment requireOwned(Optional<Payment> payment, String customerKeycloakSub) {
        return payment.filter(found -> found.customerKeycloakSub().equals(customerKeycloakSub))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
    }
}
