package com.apirat.shop.user.domain.model;

public enum PurchaseStatus {
    PENDING_PAYMENT,
    PAID,
    FAILED,
    /** The customer picked another plan before paying. */
    CANCELLED
}
