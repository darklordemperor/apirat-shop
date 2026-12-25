package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Rating;
import com.apirat.shop.catalog.domain.model.Sale;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read model for product lists.
 */
public interface ProductSearch {

    Page search(Criteria criteria);

    /** In the same order, without those that customers cannot see. */
    List<Summary> findOffered(List<UUID> ids);

    /** Shops that customers can visit, by a part of their name. */
    List<ShopName> findShops(String text, int limit);

    record ShopName(UUID id, String name) {}

    enum Sort {
        /** Whatever fits the text best. */
        RELEVANCE,
        NEWEST,
        PRICE_ASC,
        PRICE_DESC,
        /** The sale that ends first. */
        SALE_ENDS
    }

    /**
     * Null filters are ignored. Every word of the text must be in the name of the product, its category or its shop.
     * {@code publicOnly} hides hidden and blocked products and those of blocked
     * sellers, and lists sold-out products last.
     * The price filter finds products with at least one variant in that range.
     * {@code flashSale} finds what is on a sale with a limited number of units now.
     * {@code wishedBy} finds the wishlist of a customer; its newest entries are the ones added last.
     * {@code followedBy} finds the products of the shops that a customer follows.
     */
    record Criteria(
            boolean publicOnly,
            String wishedBy,
            String followedBy,
            String text,
            String categorySlug,
            UUID shopId,
            Boolean blocked,
            PriceRange price,
            boolean mallOnly,
            boolean flashSale,
            Sort sort,
            int page,
            int size) {
        private static final int MAX_SIZE = 60;

        /** The same for every page and every order of one search. */
        public Criteria withoutPage() {
            return new Criteria(
                    publicOnly,
                    wishedBy,
                    followedBy,
                    text,
                    categorySlug,
                    shopId,
                    blocked,
                    price,
                    mallOnly,
                    flashSale,
                    Sort.NEWEST,
                    0,
                    1);
        }

        public Criteria {
            text = text == null || text.isBlank() ? null : text.strip();
            categorySlug = categorySlug == null || categorySlug.isBlank() ? null : categorySlug;
            sort = sort != null
                    ? sort
                    : flashSale ? Sort.SALE_ENDS : publicOnly && text != null ? Sort.RELEVANCE : Sort.NEWEST;
            page = Math.max(0, page);
            size = Math.clamp(size, 1, MAX_SIZE);
        }

        /** For sellers and admins, who also see what customers cannot. */
        public static Criteria managed(String text, UUID shopId, Boolean blocked, int page, int size) {
            return new Criteria(
                    false, null, null, text, null, shopId, blocked, PriceRange.ANY, false, false, null, page, size);
        }

        public static Criteria followed(String customerKeycloakSub, int page, int size) {
            return new Criteria(
                    true,
                    null,
                    customerKeycloakSub,
                    null,
                    null,
                    null,
                    null,
                    PriceRange.ANY,
                    false,
                    false,
                    null,
                    page,
                    size);
        }

        public static Criteria wishlist(String customerKeycloakSub, int page, int size) {
            return new Criteria(
                    true,
                    customerKeycloakSub,
                    null,
                    null,
                    null,
                    null,
                    null,
                    PriceRange.ANY,
                    false,
                    false,
                    null,
                    page,
                    size);
        }
    }

    /** Both ends are included; null leaves an end open. */
    record PriceRange(BigDecimal min, BigDecimal max) {

        public static final PriceRange ANY = new PriceRange(null, null);
    }

    /**
     * The prices are what customers pay now. {@code regularMinPrice} is the lowest price without the sale; during a sale
     * it can be the same, when only dearer variants take part. {@code sale} is null unless one runs now,
     * and {@code preorderShipsOn} unless that day is still to come.
     */
    record Summary(
            UUID id,
            String slug,
            String name,
            String imageUrl,
            UUID shopId,
            String shopName,
            boolean mall,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            BigDecimal regularMinPrice,
            boolean onSale,
            Sale sale,
            int variantCount,
            boolean blocked,
            boolean hidden,
            boolean sellerBlocked,
            Rating rating,
            LocalDate preorderShipsOn,
            Instant createdAt) {}

    /** {@code approximate} means that nothing fits the text, and these have names that look like it. */
    record Page(List<Summary> items, int page, int size, long totalItems, boolean approximate) {

        public static Page empty(Criteria criteria) {
            return new Page(List.of(), criteria.page(), criteria.size(), 0, false);
        }
    }
}
