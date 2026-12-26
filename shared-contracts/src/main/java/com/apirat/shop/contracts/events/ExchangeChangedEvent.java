package com.apirat.shop.contracts.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Emitted by order-service when something happened to an exchange: the customer sends all units of one variant back and
 * gets as many of another variant of the same product. inventory-service keeps the replacement for them from REQUESTED
 * on, takes it out of stock when it is SHIPPED, and gives it back at every other end. {@code restocked} is true when the
 * shop puts the units that came back on sale again; it only counts for SHIPPED.
 */
public record ExchangeChangedEvent(
        UUID exchangeId,
        UUID orderId,
        String customerKeycloakSub,
        String sellerKeycloakSub,
        String shopName,
        UUID productId,
        String productName,
        UUID variantId,
        UUID replacementVariantId,
        int quantity,
        Status status,
        boolean restocked,
        Instant changedAt) {

    public static final String TOPIC = "order.exchange-changed.v1";

    public enum Status {
        REQUESTED,
        ACCEPTED,
        /** The replacement is on its way. */
        SHIPPED,
        /** By the seller. */
        REFUSED,
        SOLD_OUT,
        /** The seller did not answer, or did not send the replacement, in time. */
        EXPIRED,
        /** The customer keeps what they have. */
        WITHDRAWN
    }
}
