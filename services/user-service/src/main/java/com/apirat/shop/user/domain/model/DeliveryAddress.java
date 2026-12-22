package com.apirat.shop.user.domain.model;

import java.time.Instant;
import java.util.UUID;

/** An address the customer saved to choose at checkout. An order keeps its own copy. */
public record DeliveryAddress(
        UUID id,
        UUID userId,
        String recipientName,
        String phone,
        String address,
        boolean isDefault,
        Instant createdAt
) {
    public static final int MAX_PER_USER = 10;
}
