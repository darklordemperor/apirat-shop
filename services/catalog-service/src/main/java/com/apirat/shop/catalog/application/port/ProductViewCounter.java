package com.apirat.shop.catalog.application.port;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface ProductViewCounter {

    /** Does nothing for a product that customers cannot see. */
    void count(UUID productId, LocalDate day);

    /** Of all products of the seller since that day. */
    long countAll(String sellerKeycloakSub, LocalDate from);

    /** Most views first, without products that were deleted. */
    List<ViewedProduct> findMostViewed(String sellerKeycloakSub, LocalDate from, int limit);

    record ViewedProduct(UUID productId, String slug, String name, long views) {
    }
}
