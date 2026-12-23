package com.apirat.shop.catalog.domain.model;

import java.time.Instant;

/** The product, if any, is the one the customer was looking at. */
public record ChatMessage(
        long id,
        boolean fromShop,
        String text,
        String productName,
        String productSlug,
        Instant sentAt
) {
}
