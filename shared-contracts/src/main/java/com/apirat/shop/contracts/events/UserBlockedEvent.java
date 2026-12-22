package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by user-service on topic user.blocked.v1 when an admin blocks or unblocks a user.
 */
public record UserBlockedEvent(
        UUID userId,
        String keycloakSub,
        boolean blocked,
        Instant updatedAt
) {
    public static final String TOPIC = "user.blocked.v1";
}
