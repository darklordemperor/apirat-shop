package com.apirat.shop.user.infrastructure.messaging;

import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase;
import org.slf4j.MDC;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

@Component
public class PaymentEventsListener {

    private static final TypeReference<EventEnvelope<PaymentDecidedEvent>> PAYMENT_DECIDED = new TypeReference<>() {
    };

    private final SubscriptionUseCase subscriptions;
    private final JsonMapper jsonMapper;

    public PaymentEventsListener(SubscriptionUseCase subscriptions, JsonMapper jsonMapper) {
        this.subscriptions = subscriptions;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = PaymentDecidedEvent.TOPIC)
    public void onPaymentDecided(String message) {
        EventEnvelope<PaymentDecidedEvent> envelope = jsonMapper.readValue(message, PAYMENT_DECIDED);
        if (envelope.eventId() == null || envelope.payload() == null) {
            throw new IllegalArgumentException("Event envelope is missing eventId or payload");
        }
        MDC.put("requestId", envelope.requestId());
        try {
            subscriptions.onPaymentDecided(envelope.eventId(), envelope.payload());
        } finally {
            MDC.remove("requestId");
        }
    }
}
