package com.apirat.shop.order.domain.model;

/**
 * A checkout uses the same states up to PAID or CANCELLED; SHIPPED and COMPLETED belong to orders only.
 */
public enum OrderStatus {
    PENDING_STOCK,
    PENDING_PAYMENT,
    PAID,
    SHIPPED,
    COMPLETED,
    CANCELLED
}
