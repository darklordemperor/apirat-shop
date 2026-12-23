package com.apirat.shop.catalog.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ShopFollowerRepository {

    /** Newest first, without shops that nobody can visit now. */
    List<FollowedShop> findShops(String customerKeycloakSub);

    int count(String customerKeycloakSub);

    List<String> findFollowers(UUID shopId);

    /** False when the followers of the shop already heard such news since then. */
    boolean claimNews(UUID shopId, String kind, Instant now, Instant since);

    void add(String customerKeycloakSub, UUID shopId, Instant now);

    void remove(String customerKeycloakSub, UUID shopId);

    record FollowedShop(UUID id, String name, boolean mall) {
    }
}
