package com.apirat.shop.order.domain.model;

public enum CancelReason {
    OUT_OF_STOCK,
    /** inventory-service never answered. */
    STOCK_TIMEOUT,
    PAYMENT_FAILED,
    PAYMENT_EXPIRED,
    CUSTOMER_CANCELLED,
    /** The seller did not ship a paid order in time. */
    NOT_SHIPPED,
    /** Cash on delivery: the parcel came back to the seller. */
    NOT_ACCEPTED,
    /** An admin blocked the seller before the order was shipped. */
    SELLER_BLOCKED
}
