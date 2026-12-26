package com.apirat.shop.contracts.events;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Something about a product that certain people want to know. It changes nothing, it only informs.
 * {@code lowestPrice} is given only when it matters: the price dropped, or the news is for followers.
 */
public record ProductNewsEvent(
        List<String> recipientKeycloakSubs,
        Kind kind,
        UUID productId,
        String productSlug,
        String productName,
        String shopName,
        BigDecimal lowestPrice,
        Instant happenedAt) {

    public static final String TOPIC = "catalog.product-news.v1";

    public enum Kind {
        /** For the seller. */
        REVIEWED,
        /** For the customer who wrote the review. */
        REVIEW_REPLIED,
        /** For the seller. */
        QUESTION_ASKED,
        /** For the customer who asked. */
        QUESTION_ANSWERED,
        /** For a customer who has the product for some days and wrote no review. */
        REVIEW_REMINDER,
        /** For the seller. */
        LOW_STOCK,
        /** For customers with the product on their wishlist, like the next one. */
        BACK_IN_STOCK,
        PRICE_DROPPED,
        /** For customers who follow the shop, like the next one. */
        NEW_PRODUCT,
        /** Only of a sale with a limited number of units. */
        SALE_STARTED
    }
}
