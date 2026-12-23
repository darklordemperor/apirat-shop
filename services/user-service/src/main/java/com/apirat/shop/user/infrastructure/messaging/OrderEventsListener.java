package com.apirat.shop.user.infrastructure.messaging;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.user.application.usecase.NotificationUseCase;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OrderEventsListener {

    private static final TypeReference<EventEnvelope<OrderChangedEvent>> ORDER_CHANGED = new TypeReference<>() {
    };

    private final NotificationUseCase notifications;
    private final JsonMapper jsonMapper;

    public OrderEventsListener(NotificationUseCase notifications, JsonMapper jsonMapper) {
        this.notifications = notifications;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = OrderChangedEvent.TOPIC)
    public void onOrderChanged(String message) {
        EventEnvelope<OrderChangedEvent> envelope = jsonMapper.readValue(message, ORDER_CHANGED);
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new IllegalArgumentException("Event envelope is missing eventId or payload");
        }
        MDC.put("requestId", envelope.requestId());
        try {
            notifications.onOrderChanged(envelope.eventId(), envelope.payload());
        } finally {
            MDC.remove("requestId");
        }
    }
}
