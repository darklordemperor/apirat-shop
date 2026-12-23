package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by order-service when units of a limited sale were ordered, or given back by a cancelled order.
 * {@code claimed} is how many are taken now. {@code revision} grows with every change of the same sale, so an older
 * event that arrives late can be told apart.
 */
public record SaleUnitsClaimedEvent(UUID productId, Instant saleStartsAt, int claimed, long revision) {

    public static final String TOPIC = "order.sale-units-claimed.v1";
}
