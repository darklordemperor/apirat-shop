package com.apirat.shop.order.infrastructure.messaging;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.ExchangeOrderUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.support.messaging.PersonalDataEraser;
import com.apirat.shop.support.staff.ShopStaffDirectory;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CheckoutSagaListener {

    private static final TypeReference<EventEnvelope<ShopStaffChangedEvent>> SHOP_STAFF_CHANGED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<StockReservationDecidedEvent>> STOCK_DECIDED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<ExchangeStockDecidedEvent>> EXCHANGE_STOCK_DECIDED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<PaymentDecidedEvent>> PAYMENT_DECIDED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<RefundStatusChangedEvent>> REFUND_CHANGED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<UserBlockedEvent>> USER_BLOCKED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<AccountDeletedEvent>> ACCOUNT_DELETED = new TypeReference<>() {};

    private final CheckoutUseCase checkouts;
    private final OrderLifecycleUseCase orders;
    private final ExchangeOrderUseCase exchanges;
    private final PersonalDataEraser eraser;
    private final ShopStaffDirectory shopStaff;
    private final JsonMapper jsonMapper;

    public CheckoutSagaListener(
            CheckoutUseCase checkouts,
            OrderLifecycleUseCase orders,
            ExchangeOrderUseCase exchanges,
            PersonalDataEraser eraser,
            ShopStaffDirectory shopStaff,
            JsonMapper jsonMapper) {
        this.checkouts = checkouts;
        this.orders = orders;
        this.exchanges = exchanges;
        this.eraser = eraser;
        this.shopStaff = shopStaff;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = StockReservationDecidedEvent.TOPIC)
    public void onStockDecided(String message) {
        handle(message, STOCK_DECIDED, checkouts::onStockDecided);
    }

    @KafkaListener(topics = ExchangeStockDecidedEvent.TOPIC)
    public void onExchangeStockDecided(String message) {
        handle(message, EXCHANGE_STOCK_DECIDED, exchanges::onStockDecided);
    }

    @KafkaListener(topics = PaymentDecidedEvent.TOPIC)
    public void onPaymentDecided(String message) {
        handle(message, PAYMENT_DECIDED, checkouts::onPaymentDecided);
    }

    @KafkaListener(topics = RefundStatusChangedEvent.TOPIC)
    public void onRefundStatusChanged(String message) {
        handle(message, REFUND_CHANGED, orders::onRefundStatusChanged);
    }

    @KafkaListener(topics = UserBlockedEvent.TOPIC)
    public void onUserBlocked(String message) {
        handle(message, USER_BLOCKED, orders::onUserBlocked);
    }

    @KafkaListener(topics = AccountDeletedEvent.TOPIC)
    public void onAccountDeleted(String message) {
        handle(
                message,
                ACCOUNT_DELETED,
                (eventId, event) -> eraser.erase(eventId, AccountDeletedEvent.TOPIC, event.keycloakSub()));
    }

    @KafkaListener(topics = ShopStaffChangedEvent.TOPIC)
    public void onShopStaffChanged(String message) {
        handle(
                message,
                SHOP_STAFF_CHANGED,
                (eventId, event) -> shopStaff.change(
                        event.staffKeycloakSub(), event.ownerKeycloakSub(), event.permissions(), event.changedAt()));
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
