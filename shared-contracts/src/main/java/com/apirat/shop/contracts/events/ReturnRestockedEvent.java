package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The seller looked at the returned units of an order and says that these can be sold again. There is at most one of
 * these events per order.
 */
public record ReturnRestockedEvent(UUID orderId, List<Item> items, Instant restockedAt) {

    public static final String TOPIC = "order.return-restocked.v1";

    public record Item(UUID variantId, int quantity) {
    }
}
