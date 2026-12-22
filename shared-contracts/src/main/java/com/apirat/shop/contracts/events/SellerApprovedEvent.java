package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by user-service on topic user.seller-approved.v1 when an admin approves a seller shop.
 */
public record SellerApprovedEvent(
        UUID userId,
        String keycloakSub,
        UUID shopId,
        String shopName,
        String description,
        String phone,
        String pickupAddress,
        Instant approvedAt
) {
    public static final String TOPIC = "user.seller-approved.v1";
}
