package com.apirat.shop.order.domain.model;

public enum CouponScope {
    /** Every shop. */
    ALL,
    /** Only the shop that issued it. */
    SHOP,
    /** Only the Apirat Mall part of the cart. */
    MALL
}
