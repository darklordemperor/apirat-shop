package com.apirat.shop.payment.infrastructure.messaging;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.payment.application.usecase.ProcessPaymentUseCase;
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
            new TypeReference<>() {
            };

    private final ProcessPaymentUseCase processPayment;
    private final JsonMapper jsonMapper;

    public CheckoutEventsListener(ProcessPaymentUseCase processPayment, JsonMapper jsonMapper) {
        this.processPayment = processPayment;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = CheckoutStatusChangedEvent.TOPIC)
    public void onCheckoutStatusChanged(String message) {
        handle(message, CHECKOUT_CHANGED, processPayment::onCheckoutStatusChanged);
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
