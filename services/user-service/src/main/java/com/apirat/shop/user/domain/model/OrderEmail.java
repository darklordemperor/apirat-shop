package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * An email about an order that waits to be sent. {@code otherProducts} counts those that are not named; {@code amount}
 * is what was paid or refunded, and null when that is not known or not what the email is about.
 */
public record OrderEmail(
        UUID id,
        String recipientKeycloakSub,
        Kind kind,
        UUID orderId,
        String shopName,
        String productName,
        int otherProducts,
        BigDecimal amount,
        int attempts,
        Instant createdAt
) {

    public enum Kind {
        PAID,
        SHIPPED,
        REFUNDED
    }
}
