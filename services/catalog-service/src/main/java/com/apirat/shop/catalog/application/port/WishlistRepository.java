package com.apirat.shop.catalog.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface WishlistRepository {

    List<UUID> findProductIds(String customerKeycloakSub);

    /** Adding a product again changes nothing. */
    void add(String customerKeycloakSub, UUID productId, Instant now);

    void remove(String customerKeycloakSub, UUID productId);
}
