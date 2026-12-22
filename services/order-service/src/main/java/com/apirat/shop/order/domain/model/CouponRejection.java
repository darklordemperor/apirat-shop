package com.apirat.shop.order.domain.model;

/**
 * Why a coupon cannot be used for a cart.
 */
public enum CouponRejection {
    NOT_FOUND,
    INACTIVE,
    EXPIRED,
    USED_UP,
    /** A shop coupon needs a checkout with items of that shop only. */
    OTHER_SHOP,
    /** Nothing in the cart is sold by an Apirat Mall shop. */
    MALL_ONLY,
    TIER_REQUIRED,
    /** The member coupons of this month are used up. */
    QUOTA_USED_UP,
    MIN_SPEND,
    /** For example a shipping coupon when shipping is already free. */
    NOTHING_TO_DISCOUNT,
    SAME_TYPE,
    OTHER_ISSUER
}
