package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.application.port.ShopFollowerRepository;
import com.apirat.shop.catalog.application.port.ShopFollowerRepository.FollowedShop;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Customers follow shops to hear of new products and sales, see {@link ProductNews}. */
public class FollowShopsUseCase {

    /** Not exact when a customer adds several at the same moment; it only keeps lists from growing without end. */
    private static final int MAX_SHOPS = 200;

    private final ShopFollowerRepository followers;
    private final ProductSearch productSearch;
    private final BrowseCatalogUseCase catalog;
    private final Clock clock;

    public FollowShopsUseCase(
            ShopFollowerRepository followers, ProductSearch productSearch, BrowseCatalogUseCase catalog, Clock clock) {
        this.followers = followers;
        this.productSearch = productSearch;
        this.catalog = catalog;
        this.clock = clock;
    }

    public List<FollowedShop> listShops(String customerKeycloakSub) {
        return followers.findShops(customerKeycloakSub);
    }

    /** What the shops offer, the newest first. */
    public ProductSearch.Page listProducts(String customerKeycloakSub, int page, int size) {
        return productSearch.search(ProductSearch.Criteria.followed(customerKeycloakSub, page, size));
    }

    /** Following a shop again changes nothing. */
    public void follow(String customerKeycloakSub, UUID shopId) {
        catalog.getShop(shopId); // Not found when customers cannot see it
        if (followers.count(customerKeycloakSub) >= MAX_SHOPS) {
            throw new BusinessConflictException("following-full", "A customer follows at most " + MAX_SHOPS + " shops");
        }
        followers.add(customerKeycloakSub, shopId, Instant.now(clock));
    }

    public void unfollow(String customerKeycloakSub, UUID shopId) {
        followers.remove(customerKeycloakSub, shopId);
    }
}
