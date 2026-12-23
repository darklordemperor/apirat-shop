package com.apirat.shop.user.domain.model;

/** ORDER_* is for the customer of an order, SALE_* for its seller, SHOP_* for whoever applied to open a shop. */
public enum NotificationKind {
    ORDER_SHIPPED,
    ORDER_NOT_SHIPPED,
    ORDER_SELLER_BLOCKED,
    ORDER_AUTO_COMPLETED,
    ORDER_REFUNDED,
    ORDER_RETURN_REFUSED,
    ORDER_RETURN_ACCEPTED,
    ORDER_RETURN_REJECTED,
    SALE_NEW,
    SALE_CANCELLED,
    SALE_NOT_SHIPPED,
    SALE_COMPLETED,
    SALE_RETURN_REQUESTED,
    SALE_RETURNED,
    SHOP_APPROVED,
    SHOP_REJECTED
}
