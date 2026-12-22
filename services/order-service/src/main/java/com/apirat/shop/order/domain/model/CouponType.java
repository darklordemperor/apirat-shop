package com.apirat.shop.order.domain.model;

/**
 * What a coupon reduces. A checkout takes at most one of each.
 */
public enum CouponType {
    PRODUCT,
    SHIPPING
}
