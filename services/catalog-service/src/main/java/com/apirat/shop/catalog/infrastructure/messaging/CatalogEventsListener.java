package com.apirat.shop.catalog.infrastructure.messaging;

import com.apirat.shop.catalog.application.usecase.ReplicateSellerUseCase;
import com.apirat.shop.catalog.application.usecase.ReplicateStockUseCase;
import com.apirat.shop.catalog.application.usecase.ReviewProductUseCase;
import com.apirat.shop.contracts.events.AccountDeletedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.support.messaging.PersonalDataEraser;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class CatalogEventsListener {

    private static final TypeReference<EventEnvelope<SellerApprovedEvent>> SELLER_APPROVED = new TypeReference<>() {
    };
    private static final TypeReference<EventEnvelope<UserBlockedEvent>> USER_BLOCKED = new TypeReference<>() {
    };
    private static final TypeReference<EventEnvelope<ProductStockChangedEvent>> STOCK_CHANGED = new TypeReference<>() {
    };
    private static final TypeReference<EventEnvelope<OrderChangedEvent>> ORDER_CHANGED = new TypeReference<>() {
    };
    private static final TypeReference<EventEnvelope<AccountDeletedEvent>> ACCOUNT_DELETED = new TypeReference<>() {
    };

    private final ReplicateSellerUseCase replicateSeller;
    private final ReplicateStockUseCase replicateStock;
    private final ReviewProductUseCase reviews;
    private final PersonalDataEraser eraser;
    private final JsonMapper jsonMapper;

    public CatalogEventsListener(
            ReplicateSellerUseCase replicateSeller,
            ReplicateStockUseCase replicateStock,
            ReviewProductUseCase reviews,
            PersonalDataEraser eraser,
            JsonMapper jsonMapper
    ) {
        this.replicateSeller = replicateSeller;
        this.replicateStock = replicateStock;
        this.reviews = reviews;
        this.eraser = eraser;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = SellerApprovedEvent.TOPIC)
    public void onSellerApproved(String message) {
        handle(message, SELLER_APPROVED, replicateSeller::onSellerApproved);
    }

    @KafkaListener(topics = UserBlockedEvent.TOPIC)
    public void onUserBlocked(String message) {
        handle(message, USER_BLOCKED, replicateSeller::onUserBlocked);
    }

    @KafkaListener(topics = ProductStockChangedEvent.TOPIC)
    public void onProductStockChanged(String message) {
        handle(message, STOCK_CHANGED, replicateStock::onProductStockChanged);
    }

    @KafkaListener(topics = OrderChangedEvent.TOPIC)
    public void onOrderChanged(String message) {
        handle(message, ORDER_CHANGED, reviews::onOrderChanged);
    }

    @KafkaListener(topics = AccountDeletedEvent.TOPIC)
    public void onAccountDeleted(String message) {
        handle(message, ACCOUNT_DELETED,
                (eventId, event) -> eraser.erase(eventId, AccountDeletedEvent.TOPIC, event.keycloakSub()));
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
