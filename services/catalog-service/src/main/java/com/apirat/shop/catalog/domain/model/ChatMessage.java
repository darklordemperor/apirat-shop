package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.UUID;

/** A text or a picture. The product, if any, is the one the customer was looking at. */
public record ChatMessage(
        long id,
        boolean fromShop,
        String text,
        String productName,
        String productSlug,
        UUID pictureId,
        Instant sentAt
) {
}
