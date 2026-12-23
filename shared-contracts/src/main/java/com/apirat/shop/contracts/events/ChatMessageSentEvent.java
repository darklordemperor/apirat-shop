package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Somebody has an unread chat message. It is sent for the first one only, not for those that follow until it is read, and
 * does not say what was written.
 */
public record ChatMessageSentEvent(
        String recipientKeycloakSub,
        boolean fromShop,
        UUID shopId,
        String shopName,
        Instant sentAt
) {

    public static final String TOPIC = "catalog.chat-message-sent.v1";
}
