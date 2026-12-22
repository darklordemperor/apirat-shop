package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Admin product moderation: block, unblock and soft-delete.
 */
public class ModerateProductUseCase {

    private final ProductRepository products;
    private final ProductSearch productSearch;
    private final Clock clock;

    public ModerateProductUseCase(ProductRepository products, ProductSearch productSearch, Clock clock) {
        this.products = products;
        this.productSearch = productSearch;
        this.clock = clock;
    }

    public ProductSearch.Page list(String text, Boolean blocked, int page, int size) {
        return productSearch.search(
                new ProductSearch.Criteria(false, text, null, null, blocked, null, page, size));
    }

    public void setBlocked(UUID productId, boolean blocked) {
        requireFound(products.setBlocked(productId, blocked, Instant.now(clock)));
    }

    public void delete(UUID productId) {
        requireFound(products.softDelete(productId, Instant.now(clock)));
    }

    private static void requireFound(boolean found) {
        if (!found) {
            throw new ResourceNotFoundException("Product not found");
        }
    }
}
