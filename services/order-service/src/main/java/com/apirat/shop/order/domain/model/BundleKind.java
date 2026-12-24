package com.apirat.shop.order.domain.model;

public enum BundleKind {
    /** Enough units of the products, of whichever of them. */
    QUANTITY,
    /** One unit of every product, as often as it fits. */
    SET
}
