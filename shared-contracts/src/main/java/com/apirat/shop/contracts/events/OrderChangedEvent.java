package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Something the customer or the seller of a paid order wants to know. It moves neither money nor stock: see
 * {@link OrderCancelledEvent}, {@link OrderReturnedEvent} and {@link OrderCompletedEvent} for that.
 * {@code reason} says why the platform did it, and is null for what the customer or the seller did themselves.
 * {@code items} are those it is about: of an order that is returned in part, only the returned ones or only the others.
 * {@code amount} is what was paid or refunded, and null for everything else and in events from before it was added.
 */
public record OrderChangedEvent(
        UUID orderId,
        String customerKeycloakSub,
        String sellerKeycloakSub,
        String shopName,
        Change change,
        Reason reason,
        List<Item> items,
        BigDecimal amount,
        Instant changedAt) {

    public static final String TOPIC = "order.order-changed.v1";

    public record Item(UUID productId, String productName) {}

    public enum Change {
        PAID,
        /** Instead of PAID: the seller can send it, and the customer pays on delivery. */
        CONFIRMED,
        SHIPPED,
        /** The parcel arrived, but the customer did not confirm it yet. */
        DELIVERED,
        COMPLETED,
        CANCELLED,
        /** The customer asked to return it. */
        RETURN_REQUESTED,
        /** The seller did not agree, so an admin decides. */
        RETURN_REFUSED,
        /** The return was accepted; the refund follows. */
        RETURNED,
        /** What the customer returned arrived at the shop. */
        RETURN_DELIVERED,
        REFUNDED
    }

    public enum Reason {
        NOT_SHIPPED,
        SELLER_BLOCKED,
        /** The seller got the parcel back: the customer did not take it, or did not pay for it. */
        NOT_ACCEPTED,
        NOT_CONFIRMED,
        /** The seller did not answer the return request in time. */
        RETURN_NOT_ANSWERED,
        RETURN_ACCEPTED_BY_ADMIN,
        RETURN_REJECTED_BY_ADMIN
    }
}
