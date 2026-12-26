package com.apirat.shop.payment.application.usecase;

import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Books what carriers took from customers. The payment of the checkout grows with each of its parcels. */
public class CollectCashUseCase {

    private final PaymentRepository payments;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public CollectCashUseCase(
            PaymentRepository payments, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        this.payments = payments;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onCashCollected(UUID eventId, CashCollectedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, CashCollectedEvent.TOPIC, now)) {
                collect(event, now);
            }
            return null;
        });
    }

    /** Once for each order, whichever event tells it first. Runs in the transaction of the caller. */
    void collect(CashCollectedEvent cash, Instant now) {
        payments.insert(Payment.inCash(cash.checkoutId(), cash.customerKeycloakSub(), now), now);
        Payment payment = payments.lockByCheckout(cash.checkoutId()).orElseThrow();
        if (payments.insertCash(cash.orderId(), payment.id(), cash.amount(), cash.collectedAt())) {
            payments.updateStatus(payment.addCash(cash.amount()), now);
        }
    }
}
