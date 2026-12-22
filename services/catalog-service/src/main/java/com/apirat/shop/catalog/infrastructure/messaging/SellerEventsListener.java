package com.apirat.shop.catalog.infrastructure.messaging;

import com.apirat.shop.catalog.application.usecase.ReplicateSellerUseCase;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import java.util.function.BiConsumer;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class SellerEventsListener {

    private static final TypeReference<EventEnvelope<SellerApprovedEvent>> SELLER_APPROVED = new TypeReference<>() {
    };
    private static final TypeReference<EventEnvelope<UserBlockedEvent>> USER_BLOCKED = new TypeReference<>() {
    };

    private final ReplicateSellerUseCase replicateSeller;
    private final JsonMapper jsonMapper;

    public SellerEventsListener(ReplicateSellerUseCase replicateSeller, JsonMapper jsonMapper) {
        this.replicateSeller = replicateSeller;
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
