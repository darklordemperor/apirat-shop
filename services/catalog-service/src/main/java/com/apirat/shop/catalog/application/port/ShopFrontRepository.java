package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.ShopFront;
import com.apirat.shop.catalog.domain.model.ShopFront.Group;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ShopFrontRepository {

    /** Without deleted products. */
    ShopFront find(UUID shopId);

    /** The groups that have a product customers can see. */
    List<VisibleGroup> findVisibleGroups(UUID shopId);

    /** {@code cover} is null for none. */
    void setCover(UUID shopId, StoredPicture cover, Instant now);

    void setFeatured(UUID shopId, List<UUID> productIds);

    /** Replaces the groups of the shop. Those whose id is there already keep it. */
    void setGroups(UUID shopId, List<Group> groups);

    /** Those of the given products that belong to the shop. */
    List<UUID> findOwned(UUID shopId, List<UUID> productIds);

    /** Name and picture of products of a shop, in no particular order. */
    List<NamedProduct> findNames(UUID shopId, List<UUID> productIds);

    List<String> findQuickReplies(UUID shopId);

    void setQuickReplies(UUID shopId, List<String> texts);

    record VisibleGroup(UUID id, String name, int products) {}

    record NamedProduct(UUID id, String name, String imageUrl) {}
}
