package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Emitted by order-service on topic order.checkout-status-changed.v1 for every step of the checkout saga.
 * One topic keyed by checkoutId, so consumers always see the steps of a checkout in order:
 * inventory-service reserves, commits or releases stock; mock-payment-service opens, cancels or refunds.
 */
public record CheckoutStatusChangedEvent(
        UUID checkoutId,
        String customerKeycloakSub,
        Status status,
        BigDecimal totalAmount,
        List<Item> items,
        Instant paymentExpiresAt,
        Instant changedAt
) {
    public static final String TOPIC = "order.checkout-status-changed.v1";

    public enum Status {
        PENDING_STOCK,
        PENDING_PAYMENT,
        PAID,
        CANCELLED
    }

    public record Item(UUID variantId, int quantity) {
    }
}
