package com.apirat.shop.payment.domain.model;

public enum PaymentStatus {
    PENDING,
    /** The simulated provider did not answer: nothing was charged yet and the customer may retry. */
    PROCESSING,
    SUCCEEDED,
    FAILED,
    CANCELLED,
    PARTIALLY_REFUNDED,
    REFUNDED
}
