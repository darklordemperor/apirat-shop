package com.apirat.shop.order.domain.model;

import java.time.Instant;
import java.util.UUID;

/**
 * The customer sends all units of {@code variantId} back and gets as many of another variant of the same product.
 * {@code stockReserved} is true once the replacement is kept for them. {@code refusal} is the answer of a seller who does
 * not agree, and {@code shipment} how the customer sends the units back; both are null until then.
 */
public record Exchange(
        UUID id,
        UUID variantId,
        UUID replacementVariantId,
        String replacementOptionLabel,
        String replacementSku,
        int quantity,
        String reason,
        Status status,
        boolean stockReserved,
        String refusal,
        Instant requestedAt,
        Shipment shipment) {

    /** As in ExchangeChangedEvent. */
    public enum Status {
        REQUESTED,
        ACCEPTED,
        SHIPPED,
        REFUSED,
        SOLD_OUT,
        EXPIRED,
        WITHDRAWN
    }
}
