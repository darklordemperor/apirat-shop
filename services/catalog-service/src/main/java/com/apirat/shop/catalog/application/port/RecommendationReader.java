package com.apirat.shop.catalog.application.port;

import java.util.List;
import java.util.UUID;

/** Finds products by what customers bought. The best ones come first, and only those that can be bought now. */
public interface RecommendationReader {

    /** Bought by the customers of this product, then others of its category. */
    List<UUID> findSimilar(UUID productId, int limit);

    /**
     * Made from what the customer bought, wishes for and follows, without the products they bought or wish for
     * themselves. Empty when nothing is known about them.
     */
    List<UUID> findFor(String customerKeycloakSub, int limit);
}
