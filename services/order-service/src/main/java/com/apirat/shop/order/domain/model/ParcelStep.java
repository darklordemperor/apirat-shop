package com.apirat.shop.order.domain.model;

/**
 * In the order in which a parcel goes through them.
 */
public enum ParcelStep {
    PICKED_UP,
    SORTED,
    OUT_FOR_DELIVERY,
    DELIVERED
}
