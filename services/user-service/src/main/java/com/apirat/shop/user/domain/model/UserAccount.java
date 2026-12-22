package com.apirat.shop.user.domain.model;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure domain aggregate representing a user account owned by user-service.
 */
public record UserAccount(
        UUID id,
        String keycloakSub,
        String username,
        String email,
        String displayName,
        boolean blocked,
        Instant createdAt,
        Instant updatedAt
) {
    public UserAccount {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(keycloakSub, "keycloakSub must not be null");
        Objects.requireNonNull(username, "username must not be null");
        Objects.requireNonNull(email, "email must not be null");
        Objects.requireNonNull(displayName, "displayName must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    public static UserAccount createNew(
            String keycloakSub,
            String username,
            String email,
            String displayName,
            Instant now
    ) {
        return new UserAccount(
                UUID.randomUUID(),
                keycloakSub,
                username,
                email,
                displayName,
                false,
                now,
                now
        );
    }
}
