package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Rating;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Read model for product lists.
 */
public interface ProductSearch {

    Page search(Criteria criteria);

    enum Sort {
        NEWEST,
        PRICE_ASC,
        PRICE_DESC
    }

    /**
     * Null filters are ignored. {@code publicOnly} hides hidden and blocked products and those of blocked
     * sellers, and lists sold-out products last.
     * The price filter finds products with at least one variant in that range.
     * {@code wishedBy} finds the wishlist of a customer; its newest entries are the ones added last.
     */
    record Criteria(
            boolean publicOnly,
            String wishedBy,
            String text,
            String categorySlug,
            UUID shopId,
            Boolean blocked,
            PriceRange price,
            boolean mallOnly,
            Sort sort,
            int page,
            int size
    ) {
        private static final int MAX_SIZE = 60;

        public Criteria {
            text = text == null || text.isBlank() ? null : text.strip();
            categorySlug = categorySlug == null || categorySlug.isBlank() ? null : categorySlug;
            sort = sort == null ? Sort.NEWEST : sort;
            page = Math.max(0, page);
            size = Math.clamp(size, 1, MAX_SIZE);
        }

        /** For sellers and admins, who also see what customers cannot. */
        public static Criteria managed(String text, UUID shopId, Boolean blocked, int page, int size) {
            return new Criteria(false, null, text, null, shopId, blocked, PriceRange.ANY, false, null, page, size);
        }

        public static Criteria wishlist(String customerKeycloakSub, int page, int size) {
            return new Criteria(
                    true, customerKeycloakSub, null, null, null, null, PriceRange.ANY, false, null, page, size);
        }
    }

    /** Both ends are included; null leaves an end open. */
    record PriceRange(BigDecimal min, BigDecimal max) {

        public static final PriceRange ANY = new PriceRange(null, null);
    }

    /**
     * The prices are what customers pay now. {@code regularMinPrice} is the lowest price without the sale; during a sale
     * it can be the same, when only dearer variants take part.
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
            int variantCount,
            boolean blocked,
            boolean hidden,
            boolean sellerBlocked,
            Rating rating,
            Instant createdAt
    ) {
    }

    record Page(List<Summary> items, int page, int size, long totalItems) {

        public static Page empty(Criteria criteria) {
            return new Page(List.of(), criteria.page(), criteria.size(), 0);
        }
    }
}
