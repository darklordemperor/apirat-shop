package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ProductSearch.Summary;
import com.apirat.shop.catalog.application.port.RecommendationReader;
import java.util.List;
import java.util.UUID;

public class RecommendProductsUseCase {

    private static final int LIMIT = 10;

    private final RecommendationReader recommendations;
    private final ProductSearch productSearch;

    public RecommendProductsUseCase(RecommendationReader recommendations, ProductSearch productSearch) {
        this.recommendations = recommendations;
        this.productSearch = productSearch;
    }

    /** For somebody who looks at this product. Empty when it does not exist. */
    public List<Summary> similarTo(UUID productId) {
        return productSearch.findOffered(recommendations.findSimilar(productId, LIMIT));
    }

    /** Those of the given products that can be bought, in the same order. */
    public List<Summary> offeredOf(List<UUID> productIds) {
        return productSearch.findOffered(productIds);
    }

    public List<Summary> forCustomer(String customerKeycloakSub) {
        return productSearch.findOffered(recommendations.findFor(customerKeycloakSub, LIMIT));
    }
}
