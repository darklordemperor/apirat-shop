package com.apirat.shop.catalog.domain.model;

/** The same names as in order-service. */
public enum Carrier {
    THAILAND_POST,
    FLASH_EXPRESS,
    J_AND_T,
    KEX,
    SPX,
    /** Whichever the shop likes. */
    OTHER,
    /** The shop itself. */
    SHOP
}
