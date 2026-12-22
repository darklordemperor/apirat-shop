package com.apirat.shop.payment.domain.model;

public enum RefundStatus {
    PENDING,
    /** The simulated provider did not answer: nothing was paid back yet and the refund may be retried. */
    PROCESSING,
    SUCCEEDED,
    FAILED
}
