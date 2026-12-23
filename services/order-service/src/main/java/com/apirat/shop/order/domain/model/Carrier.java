package com.apirat.shop.order.domain.model;

/**
 * Who brings a parcel to the customer.
 */
public enum Carrier {
    THAILAND_POST,
    FLASH_EXPRESS,
    J_AND_T,
    KEX,
    SPX,
    OTHER,
    /** The shop itself, so there may be no tracking number. */
    SHOP
}
