package com.apirat.shop.contracts.user;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Public user profile contract returned by user-service (/api/v1/users/me).
 */
public record UserProfileDto(
        UUID id,
        String keycloakSub,
        String username,
        String email,
        String displayName,
        boolean blocked,
        Set<String> roles,
        Instant createdAt
) {
}
