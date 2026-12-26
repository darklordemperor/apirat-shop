package com.apirat.shop.catalog.domain.model;

import java.util.List;
import java.util.UUID;

/** What a shop shows on its own page. {@code coverPictureId} is null without one. Both lists are in the order of the shop. */
public record ShopFront(UUID coverPictureId, List<UUID> featuredProductIds, List<Group> groups) {

    public static final int MAX_FEATURED = 12;
    public static final int MAX_GROUPS = 20;
    public static final int MAX_PRODUCTS_IN_GROUP = 200;

    public record Group(UUID id, String name, List<UUID> productIds) {}
}
