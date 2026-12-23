package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/** Somebody deleted their account: every service removes what it knows about them. */
public record AccountDeletedEvent(UUID userId, String keycloakSub, Instant deletedAt) {

    public static final String TOPIC = "user.account-deleted.v1";
}
