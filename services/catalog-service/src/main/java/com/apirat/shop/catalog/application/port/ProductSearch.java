package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.OptionGroup;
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

    /**
     * What customers can choose between in the products of a search, whatever they chose already: the most common option
     * groups with their most common values. Looks at the first products only when there are very many.
     */
    List<OptionGroup> findOptions(Criteria criteria);

    /** Shops that customers can visit, by a part of their name. */
    List<ShopName> findShops(String text, int limit);

    record ShopName(UUID id, String name) {}

    enum Sort {
        /** Whatever fits the text best. */
        RELEVANCE,
        NEWEST,
        PRICE_ASC,
        PRICE_DESC,
        /** What most customers bought and kept. */
        BEST_SELLING,
        /** Few reviews count less than many. Products without one come last. */
        TOP_RATED,
        /** The sale that ends first. */
        SALE_ENDS
    }

    /**
     * Null filters are ignored. Every word of the text must be in the name of the product, its category or its shop.
     * {@code publicOnly} hides hidden and blocked products and those of blocked
     * sellers, and lists sold-out products last.
     * {@code categorySlug} also finds what is in the categories below it.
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
            Filters filters,
            Sort sort,
            int page,
            int size) {
        private static final int MAX_SIZE = 60;

        /** The same for every page and every order of one search. */
        public Criteria withoutPage() {
            return new Criteria(
                    publicOnly, wishedBy, followedBy, text, categorySlug, shopId, blocked, filters, Sort.NEWEST, 0, 1);
        }

        /** The same before the customer chose a size or a color. */
        public Criteria withoutOptions() {
            return new Criteria(
                    publicOnly,
                    wishedBy,
                    followedBy,
                    text,
                    categorySlug,
                    shopId,
                    blocked,
                    filters.withoutOptions(),
                    sort,
                    page,
                    size);
        }

        public Criteria {
            text = text == null || text.isBlank() ? null : text.strip();
            categorySlug = categorySlug == null || categorySlug.isBlank() ? null : categorySlug;
            sort = sort != null
                    ? sort
                    : filters.flashSale() ? Sort.SALE_ENDS : publicOnly && text != null ? Sort.RELEVANCE : Sort.NEWEST;
            page = Math.max(0, page);
            size = Math.clamp(size, 1, MAX_SIZE);
        }

        /** For sellers and admins, who also see what customers cannot. */
        public static Criteria managed(String text, UUID shopId, Boolean blocked, int page, int size) {
            return new Criteria(false, null, null, text, null, shopId, blocked, Filters.NONE, null, page, size);
        }

        public static Criteria followed(String customerKeycloakSub, int page, int size) {
            return new Criteria(
                    true, null, customerKeycloakSub, null, null, null, null, Filters.NONE, null, page, size);
        }

        public static Criteria wishlist(String customerKeycloakSub, int page, int size) {
            return new Criteria(
                    true, customerKeycloakSub, null, null, null, null, null, Filters.NONE, null, page, size);
        }
    }

    /**
     * What a customer narrows a list with. The price finds products with at least one variant in that range,
     * {@code flashSale} what is on a sale with a limited number of units now, and {@code ready} what a shop can send now:
     * in stock, no pre-order and the shop not on holiday. {@code minStars} is null for any rating, also none.
     * One variant has to have a chosen value of every group in {@code options}, and with {@code ready} just this one has to
     * be in stock. {@code groupId} is a group that a shop made of its products, or null.
     */
    record Filters(
            PriceRange price,
            boolean mallOnly,
            boolean flashSale,
            boolean ready,
            Integer minStars,
            UUID groupId,
            List<OptionChoice> options) {

        public static final Filters NONE = new Filters(PriceRange.ANY, false, false, false, null, null, List.of());

        public Filters {
            options = List.copyOf(options);
        }

        private Filters withoutOptions() {
            return new Filters(price, mallOnly, flashSale, ready, minStars, groupId, List.of());
        }
    }

    /** Such as the size M. Small and capital letters are the same. */
    record OptionChoice(String group, String value) {}

    /** Both ends are included; null leaves an end open. */
    record PriceRange(BigDecimal min, BigDecimal max) {

        public static final PriceRange ANY = new PriceRange(null, null);
    }

    /**
     * The prices are what customers pay now. {@code regularMinPrice} is the lowest price without the sale; during a sale
     * it can be the same, when only dearer variants take part. {@code sale} is null unless one runs now,
     * {@code preorderShipsOn} unless that day is still to come, and {@code publishAt} unless a hidden product comes on
     * sale by itself.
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
            boolean draft,
            Instant publishAt,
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
