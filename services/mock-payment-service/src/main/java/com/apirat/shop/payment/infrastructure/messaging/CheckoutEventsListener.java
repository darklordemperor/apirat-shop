package com.apirat.shop.payment.infrastructure.messaging;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.payment.application.usecase.CollectCashUseCase;
import com.apirat.shop.payment.application.usecase.CompareBooksUseCase;
import com.apirat.shop.payment.application.usecase.ManageWalletUseCase;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
import com.apirat.shop.payment.application.usecase.RefundOrderUseCase;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CheckoutEventsListener {

    private static final TypeReference<EventEnvelope<CheckoutStatusChangedEvent>> CHECKOUT_CHANGED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<SubscriptionPurchaseChangedEvent>> PURCHASE_CHANGED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<CashCollectedEvent>> CASH_COLLECTED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<OrderCancelledEvent>> ORDER_CANCELLED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<OrderReturnedEvent>> ORDER_RETURNED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<OrderCompletedEvent>> ORDER_COMPLETED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<AccountDeletedEvent>> ACCOUNT_DELETED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<OrderBooksEvent>> ORDER_BOOKS = new TypeReference<>() {};

    private final ProcessPaymentUseCase processPayment;
    private final CollectCashUseCase collectCash;
    private final RefundOrderUseCase refundOrder;
    private final ManageWalletUseCase wallets;
    private final CompareBooksUseCase compareBooks;
    private final JsonMapper jsonMapper;

    public CheckoutEventsListener(
            ProcessPaymentUseCase processPayment,
            CollectCashUseCase collectCash,
            RefundOrderUseCase refundOrder,
            ManageWalletUseCase wallets,
            CompareBooksUseCase compareBooks,
            JsonMapper jsonMapper) {
        this.processPayment = processPayment;
        this.collectCash = collectCash;
        this.refundOrder = refundOrder;
        this.wallets = wallets;
        this.compareBooks = compareBooks;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = CheckoutStatusChangedEvent.TOPIC)
    public void onCheckoutStatusChanged(String message) {
        handle(message, CHECKOUT_CHANGED, processPayment::onCheckoutStatusChanged);
    }

    @KafkaListener(topics = SubscriptionPurchaseChangedEvent.TOPIC)
    public void onSubscriptionPurchaseChanged(String message) {
        handle(message, PURCHASE_CHANGED, processPayment::onSubscriptionPurchaseChanged);
    }

    @KafkaListener(topics = CashCollectedEvent.TOPIC)
    public void onCashCollected(String message) {
        handle(message, CASH_COLLECTED, collectCash::onCashCollected);
    }

    @KafkaListener(topics = OrderCancelledEvent.TOPIC)
    public void onOrderCancelled(String message) {
        handle(message, ORDER_CANCELLED, refundOrder::onOrderCancelled);
    }

    @KafkaListener(topics = OrderReturnedEvent.TOPIC)
    public void onOrderReturned(String message) {
        handle(message, ORDER_RETURNED, refundOrder::onOrderReturned);
    }

    @KafkaListener(topics = OrderCompletedEvent.TOPIC)
    public void onOrderCompleted(String message) {
        handle(message, ORDER_COMPLETED, wallets::onOrderCompleted);
    }

    @KafkaListener(topics = OrderBooksEvent.TOPIC)
    public void onOrderBooks(String message) {
        handle(message, ORDER_BOOKS, compareBooks::onOrderBooks);
    }

    @KafkaListener(topics = AccountDeletedEvent.TOPIC)
    public void onAccountDeleted(String message) {
        handle(message, ACCOUNT_DELETED, wallets::onAccountDeleted);
    }

    private <T> void handle(String message, TypeReference<EventEnvelope<T>> type, BiConsumer<UUID, T> handler) {
        EventEnvelope<T> envelope = jsonMapper.readValue(message, type);
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new IllegalArgumentException("Event envelope is missing eventId or payload");
        }
        MDC.put("requestId", envelope.requestId());
        try {
            handler.accept(envelope.eventId(), envelope.payload());
        } finally {
            MDC.remove("requestId");
        }
    }
}
