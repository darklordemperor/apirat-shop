package com.apirat.shop.user.domain.model;

import java.time.Instant;
import java.util.UUID;

/** An address the customer saved to choose at checkout. An order keeps its own copy. {@code postalCode} can be null in old ones. */
public record DeliveryAddress(
        UUID id,
        UUID userId,
        String recipientName,
        String phone,
        String address,
        String postalCode,
        boolean isDefault,
        Instant createdAt
) {
    public static final int MAX_PER_USER = 10;
}
