package com.apirat.shop.order.domain.model;

public enum RefundStatus {
    PENDING,
    /** The provider did not answer; the refund can be tried again. */
    PROCESSING,
    SUCCEEDED,
    FAILED
}
