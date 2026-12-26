package com.apirat.shop.user.infrastructure.messaging;

import com.apirat.shop.contracts.events.ChatMessageSentEvent;
import com.apirat.shop.contracts.events.CouponExpiringEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.ProductNewsEvent;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
import java.util.UUID;
import java.util.function.BiConsumer;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class NewsEventsListener {

    private static final TypeReference<EventEnvelope<OrderChangedEvent>> ORDER_CHANGED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<ExchangeChangedEvent>> EXCHANGE_CHANGED = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<ProductNewsEvent>> PRODUCT_NEWS = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<CouponExpiringEvent>> COUPON_EXPIRING = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<ChatMessageSentEvent>> CHAT_MESSAGE = new TypeReference<>() {};

    private final NotificationUseCase notifications;
    private final JsonMapper jsonMapper;

    public NewsEventsListener(NotificationUseCase notifications, JsonMapper jsonMapper) {
        this.notifications = notifications;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = OrderChangedEvent.TOPIC)
    public void onOrderChanged(String message) {
        handle(message, ORDER_CHANGED, notifications::onOrderChanged);
    }

    @KafkaListener(topics = ExchangeChangedEvent.TOPIC)
    public void onExchangeChanged(String message) {
        handle(message, EXCHANGE_CHANGED, notifications::onExchangeChanged);
    }

    @KafkaListener(topics = ProductNewsEvent.TOPIC)
    public void onProductNews(String message) {
        handle(message, PRODUCT_NEWS, notifications::onProductNews);
    }

    @KafkaListener(topics = CouponExpiringEvent.TOPIC)
    public void onCouponExpiring(String message) {
        handle(message, COUPON_EXPIRING, notifications::onCouponExpiring);
    }

    @KafkaListener(topics = ChatMessageSentEvent.TOPIC)
    public void onChatMessageSent(String message) {
        handle(message, CHAT_MESSAGE, notifications::onChatMessageSent);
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
