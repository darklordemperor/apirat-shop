package com.apirat.shop.catalog.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface WishlistRepository {

    List<UUID> findProductIds(String customerKeycloakSub);

    List<String> findCustomers(UUID productId);

    /** Returns false when customers were already told this kind of news about the product after {@code since}. */
    boolean claimNews(UUID productId, String kind, Instant now, Instant since);

    /** Adding a product again changes nothing. */
    void add(String customerKeycloakSub, UUID productId, Instant now);

    void remove(String customerKeycloakSub, UUID productId);
}
