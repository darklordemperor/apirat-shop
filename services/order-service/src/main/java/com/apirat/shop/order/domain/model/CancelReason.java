package com.apirat.shop.order.domain.model;

public enum CancelReason {
    OUT_OF_STOCK,
    PAYMENT_FAILED,
    PAYMENT_EXPIRED,
    CUSTOMER_CANCELLED,
    /** The seller did not ship a paid order in time. */
    NOT_SHIPPED
}
