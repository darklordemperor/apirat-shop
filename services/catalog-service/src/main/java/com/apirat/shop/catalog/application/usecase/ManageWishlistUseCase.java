package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.WishlistRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class ManageWishlistUseCase {

    /** Not exact when a customer adds several at the same moment; it only keeps lists from growing without end. */
    private static final int MAX_ITEMS = 200;

    private final WishlistRepository wishlist;
    private final ProductSearch productSearch;
    private final BrowseCatalogUseCase catalog;
    private final Clock clock;

    public ManageWishlistUseCase(
            WishlistRepository wishlist, ProductSearch productSearch, BrowseCatalogUseCase catalog, Clock clock) {
        this.wishlist = wishlist;
        this.productSearch = productSearch;
        this.catalog = catalog;
        this.clock = clock;
    }

    public ProductSearch.Page list(String customerKeycloakSub, int page, int size) {
        return productSearch.search(ProductSearch.Criteria.wishlist(customerKeycloakSub, page, size));
    }

    public List<UUID> listProductIds(String customerKeycloakSub) {
        return wishlist.findProductIds(customerKeycloakSub);
    }

    public void add(String customerKeycloakSub, UUID productId) {
        catalog.getProduct(productId.toString()); // Not found when customers cannot see it
        List<UUID> present = wishlist.findProductIds(customerKeycloakSub);
        if (present.size() >= MAX_ITEMS && !present.contains(productId)) {
            throw new BusinessConflictException("wishlist-full", "A wishlist holds at most " + MAX_ITEMS + " products");
        }
        wishlist.add(customerKeycloakSub, productId, Instant.now(clock));
    }

    public void remove(String customerKeycloakSub, UUID productId) {
        wishlist.remove(customerKeycloakSub, productId);
    }
}
