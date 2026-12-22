package com.apirat.shop.inventory.domain.model;

import java.util.UUID;

public record StockItem(UUID variantId, UUID productId, int onHand, int reserved) {

    public int available() {
        return onHand - reserved;
    }
}
