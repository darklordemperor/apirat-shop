package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by inventory-service on topic inventory.product-stock-changed.v1 when a product sells out or can be
 * bought again, so catalog-service can list sold-out products last. A new product starts as sold out.
 */
public record ProductStockChangedEvent(UUID productId, boolean inStock, Instant changedAt) {

    public static final String TOPIC = "inventory.product-stock-changed.v1";
}
