package com.apirat.shop.order.domain.model;

import java.util.UUID;

public record CartLine(UUID variantId, int quantity) {

    public static final int MAX_QUANTITY = 99;
    /** Keeps one catalog and one stock lookup per cart. */
    public static final int MAX_LINES = 50;
}
