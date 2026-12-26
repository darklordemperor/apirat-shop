package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Emitted by order-service on topic order.checkout-status-changed.v1 for every step of the checkout saga.
 * One topic keyed by checkoutId, so consumers always see the steps of a checkout in order:
 * inventory-service reserves, commits or releases stock; mock-payment-service opens, cancels or refunds.
 * Who pays on delivery goes from PENDING_STOCK to PAID at once, see {@link CashCollectedEvent}.
 */
public record CheckoutStatusChangedEvent(
        UUID checkoutId,
        String customerKeycloakSub,
        Status status,
        BigDecimal totalAmount,
        List<Item> items,
        Instant paymentExpiresAt,
        Instant changedAt) {
    public static final String TOPIC = "order.checkout-status-changed.v1";

    public enum Status {
        PENDING_STOCK,
        PENDING_PAYMENT,
        PAID,
        CANCELLED
    }

    /** {@code orderId} is the order of the shop that sells it, and null in events from before it was added. */
    public record Item(UUID variantId, int quantity, UUID orderId) {}
}
