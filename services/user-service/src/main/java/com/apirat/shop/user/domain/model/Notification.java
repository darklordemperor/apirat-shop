package com.apirat.shop.user.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * News for one user. {@code orderId} and {@code productName} are null when it is not about an order;
 * {@code otherProducts} counts the products of the order that are not named.
 */
public record Notification(
        UUID id,
        String recipientKeycloakSub,
        NotificationKind kind,
        UUID orderId,
        String shopName,
        String productName,
        int otherProducts,
        Instant createdAt,
        boolean read
) {

    public static Notification aboutShop(String recipientKeycloakSub, NotificationKind kind, String shopName, Instant now) {
        return new Notification(UUID.randomUUID(), recipientKeycloakSub, kind, null, shopName, null, 0, now, false);
    }
}
