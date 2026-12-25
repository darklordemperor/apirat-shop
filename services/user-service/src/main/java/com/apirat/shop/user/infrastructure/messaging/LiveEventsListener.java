package com.apirat.shop.user.infrastructure.messaging;

import com.apirat.shop.contracts.events.ChatChangedEvent;
import com.apirat.shop.contracts.events.EventEnvelope;
import com.apirat.shop.contracts.events.NotificationCreatedEvent;
import com.apirat.shop.contracts.security.ShopPermission;
import com.apirat.shop.user.application.port.ShopStaffRepository;
import com.apirat.shop.user.presentation.live.LiveConnections;
import java.util.Map;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Passes events on to open pages. Every instance reads all of them, because it does not know who is connected to the
 * others, and only those from now on.
 */
@Component
public class LiveEventsListener {

    private static final Logger log = LoggerFactory.getLogger(LiveEventsListener.class);
    private static final String OWN_GROUP = "${spring.kafka.consumer.group-id}-live-${random.uuid}";
    private static final String ONLY_NEW = "auto.offset.reset=latest";
    private static final TypeReference<EventEnvelope<ChatChangedEvent>> CHAT = new TypeReference<>() {};
    private static final TypeReference<EventEnvelope<NotificationCreatedEvent>> NOTIFICATION = new TypeReference<>() {};

    private final LiveConnections connections;
    private final ShopStaffRepository staff;
    private final JsonMapper jsonMapper;

    public LiveEventsListener(LiveConnections connections, ShopStaffRepository staff, JsonMapper jsonMapper) {
        this.connections = connections;
        this.staff = staff;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = ChatChangedEvent.TOPIC, groupId = OWN_GROUP, properties = ONLY_NEW)
    public void onChatChanged(String message) {
        handle(message, CHAT, event -> {
            Map<String, Object> data = Map.of("shopId", event.shopId(), "conversationId", event.conversationId());
            connections.tell(event.customerKeycloakSub(), "chat", data);
            connections.tell(event.shopOwnerKeycloakSub(), "chat", data);
            staff.findStaffWith(event.shopOwnerKeycloakSub(), ShopPermission.CHAT)
                    .forEach(sub -> connections.tell(sub, "chat", data));
        });
    }

    @KafkaListener(topics = NotificationCreatedEvent.TOPIC, groupId = OWN_GROUP, properties = ONLY_NEW)
    public void onNotificationCreated(String message) {
        handle(
                message,
                NOTIFICATION,
                event -> connections.tell(event.recipientKeycloakSub(), "notification", Map.of()));
    }

    /** Never a dead letter: when it can be tried again, nobody waits for it any more. */
    private <T> void handle(String message, TypeReference<EventEnvelope<T>> type, Consumer<T> handler) {
        try {
            handler.accept(jsonMapper.readValue(message, type).payload());
        } catch (JacksonException | NullPointerException ex) {
            log.warn("Not a live event: {}", ex.toString());
        }
    }
}
