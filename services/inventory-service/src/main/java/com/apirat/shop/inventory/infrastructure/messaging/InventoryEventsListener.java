package com.apirat.shop.inventory.infrastructure.messaging;

import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.contracts.events.ShopStaffChangedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.inventory.application.usecase.CompareBooksUseCase;
import com.apirat.shop.inventory.application.usecase.ManageStockUseCase;
import com.apirat.shop.inventory.application.usecase.ReserveStockUseCase;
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
public class InventoryEventsListener {

    private static final TypeReference<EventEnvelope<ShopStaffChangedEvent>> SHOP_STAFF_CHANGED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<VariantCreatedEvent>> VARIANT_CREATED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<CheckoutStatusChangedEvent>> CHECKOUT_CHANGED =
            new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<OrderCancelledEvent>> ORDER_CANCELLED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<ExchangeChangedEvent>> EXCHANGE_CHANGED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<ReturnRestockedEvent>> RETURN_RESTOCKED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<AccountDeletedEvent>> ACCOUNT_DELETED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<OrderBooksEvent>> ORDER_BOOKS = new TypeReference<>() {};

    private final ManageStockUseCase manageStock;
    private final ReserveStockUseCase reserveStock;
    private final CompareBooksUseCase compareBooks;
    private final PersonalDataEraser eraser;
    private final ShopStaffDirectory shopStaff;
    private final JsonMapper jsonMapper;

    public InventoryEventsListener(
            ManageStockUseCase manageStock,
            ReserveStockUseCase reserveStock,
            CompareBooksUseCase compareBooks,
            PersonalDataEraser eraser,
            ShopStaffDirectory shopStaff,
            JsonMapper jsonMapper) {
        this.manageStock = manageStock;
        this.reserveStock = reserveStock;
        this.compareBooks = compareBooks;
        this.eraser = eraser;
        this.shopStaff = shopStaff;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = VariantCreatedEvent.TOPIC)
    public void onVariantCreated(String message) {
        handle(message, VARIANT_CREATED, manageStock::onVariantCreated);
    }

    @KafkaListener(topics = CheckoutStatusChangedEvent.TOPIC)
    public void onCheckoutStatusChanged(String message) {
        handle(message, CHECKOUT_CHANGED, reserveStock::onCheckoutStatusChanged);
    }

    @KafkaListener(topics = OrderCancelledEvent.TOPIC)
    public void onOrderCancelled(String message) {
        handle(message, ORDER_CANCELLED, reserveStock::onOrderCancelled);
    }

    @KafkaListener(topics = ExchangeChangedEvent.TOPIC)
    public void onExchangeChanged(String message) {
        handle(message, EXCHANGE_CHANGED, reserveStock::onExchangeChanged);
    }

    @KafkaListener(topics = ReturnRestockedEvent.TOPIC)
    public void onReturnRestocked(String message) {
        handle(message, RETURN_RESTOCKED, manageStock::onReturnRestocked);
    }

    @KafkaListener(topics = OrderBooksEvent.TOPIC)
    public void onOrderBooks(String message) {
        handle(message, ORDER_BOOKS, compareBooks::onOrderBooks);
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
