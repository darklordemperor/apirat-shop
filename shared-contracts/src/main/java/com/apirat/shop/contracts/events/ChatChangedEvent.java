package com.apirat.shop.contracts.events;

import java.util.UUID;

/** Somebody wrote or read something in a chat. Pages that show it load it again; it does not say what was written. */
public record ChatChangedEvent(
        String customerKeycloakSub,
        String shopOwnerKeycloakSub,
        UUID shopId,
        UUID conversationId
) {

    public static final String TOPIC = "catalog.chat-changed.v1";
}
