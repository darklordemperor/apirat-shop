package com.apirat.shop.order.domain.model;

/**
 * A checkout uses the same states up to PAID or CANCELLED; the others belong to orders only.
 */
public enum OrderStatus {
    PENDING_STOCK,
    PENDING_PAYMENT,
    /** The seller has to send it. The customer paid, or will pay on delivery: see {@link Cash}. */
    PAID,
    SHIPPED,
    /** The seller has to accept or refuse the exchange. Afterwards the order is SHIPPED again. */
    EXCHANGE_REQUESTED,
    /** The seller has to send the replacement. */
    EXCHANGE_ACCEPTED,
    /** The seller has to accept or refuse the return. */
    RETURN_REQUESTED,
    /** The seller refused, so an admin has to decide. */
    RETURN_DISPUTED,
    RETURNED,
    COMPLETED,
    CANCELLED
}
