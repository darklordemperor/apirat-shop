package com.apirat.shop.inventory.application.port;

import com.apirat.shop.inventory.domain.model.StockMovement;
import java.util.List;
import java.util.UUID;

/** What happened to the units on hand. */
public interface StockHistory {

    /** {@code actorSub} is null when no person did it. */
    void add(StockMovement movement, String actorSub);

    /** Of all variants of a product of this seller, newest first. */
    MovementPage findByProduct(String sellerKeycloakSub, UUID productId, int page, int size);

    record MovementPage(List<StockMovement> items, int page, int size, long totalItems) {
    }
}
