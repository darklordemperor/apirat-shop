package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Emitted by order-service on topic order.books.v1 every night: what it knows about finished checkouts, some in every
 * event. The services that hold money and stock compare it with their own records. It changes nothing by itself.
 * {@code until}: whatever changed later than that is not in here, and is compared the next night.
 */
public record OrderBooksEvent(Instant until, List<Checkout> checkouts) {

    public static final String TOPIC = "order.books.v1";

    /** {@code paid} is false when it was cancelled before the payment counted, so nobody may keep money for it. */
    public record Checkout(UUID checkoutId, boolean paid, BigDecimal amount, List<Order> orders) {
    }

    /**
     * {@code refund} is null when nothing has to be paid back, and {@code refunded} tells whether the customer has it.
     * {@code sold} is what the seller gets together with the commission, null until the order is completed.
     */
    public record Order(
            UUID orderId,
            boolean cancelled,
            BigDecimal refund,
            boolean refunded,
            BigDecimal sold,
            List<Item> items
    ) {
    }

    public record Item(UUID variantId, int quantity) {
    }
}
