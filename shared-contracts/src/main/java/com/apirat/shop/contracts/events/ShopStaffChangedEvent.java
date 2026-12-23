package com.apirat.shop.contracts.events;

import com.apirat.shop.contracts.security.ShopPermission;
import java.time.Instant;
import java.util.Set;

/**
 * Emitted by user-service when somebody starts or stops working for a shop, or may do something else there. A person
 * works for one shop at most. Without permissions they no longer have access to any.
 */
public record ShopStaffChangedEvent(
        String staffKeycloakSub, String ownerKeycloakSub, Set<ShopPermission> permissions, Instant changedAt) {

    public static final String TOPIC = "user.shop-staff-changed.v1";
}
