package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by catalog-service on topic catalog.variant-created.v1 for every new sellable variant,
 * so inventory-service can open a stock record and authorize the owning seller locally.
 * {@code openingStock} is how many units there are from the start; null, as in older events, means none.
 */
public record VariantCreatedEvent(
        UUID variantId,
        UUID productId,
        UUID shopId,
        String sellerKeycloakSub,
        String sku,
        Integer openingStock,
        Instant createdAt
) {
    public static final String TOPIC = "catalog.variant-created.v1";
}
