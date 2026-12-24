package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.UUID;

/** What a customer wants to know about a product. {@code answer} and its time are null until the shop answers. */
public record Question(
        UUID id,
        UUID productId,
        String customerKeycloakSub,
        String customerName,
        String text,
        Instant askedAt,
        String answer,
        Instant answeredAt
) {
}
