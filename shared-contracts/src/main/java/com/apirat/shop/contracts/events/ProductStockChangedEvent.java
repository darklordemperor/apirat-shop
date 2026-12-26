package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Emitted by inventory-service on topic inventory.product-stock-changed.v1 when a variant of a product sells out or can be
 * bought again, so catalog-service can list sold-out products last and find the sizes that are left. A new product starts
 * as sold out. {@code availableVariantIds} is null in events from before it was there.
 */
public record ProductStockChangedEvent(
        UUID productId, boolean inStock, List<UUID> availableVariantIds, Instant changedAt) {

    public static final String TOPIC = "inventory.product-stock-changed.v1";
}
