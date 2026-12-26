package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Customers bought so much of a product that the seller wants to know. It comes at most once a day per product.
 */
public record StockLowEvent(UUID productId, Instant happenedAt) {

    public static final String TOPIC = "inventory.stock-low.v1";
}
