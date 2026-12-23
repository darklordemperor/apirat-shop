package com.apirat.shop.user.domain.model;

import com.apirat.shop.contracts.security.ShopPermission;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Somebody who works for a shop, or was only invited to while {@code acceptedAt} is null. */
public record ShopStaffMember(
        UUID id,
        String ownerKeycloakSub,
        String staffKeycloakSub,
        Set<ShopPermission> permissions,
        Instant invitedAt,
        Instant acceptedAt
) {

    public boolean accepted() {
        return acceptedAt != null;
    }
}
