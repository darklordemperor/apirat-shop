package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What a customer thinks of a product they bought. There is one per customer and product.
 * {@code sellerReply} and its time are null until the shop answers. {@code helpfulCount} customers said it helped them.
 */
public record Review(
        UUID id,
        UUID productId,
        String customerKeycloakSub,
        String reviewerName,
        int stars,
        String text,
        Instant createdAt,
        Instant updatedAt,
        String sellerReply,
        Instant sellerRepliedAt,
        List<UUID> pictureIds,
        int helpfulCount
) {

    public static final int MAX_PICTURES = 4;

    /** Shows that it is a person without telling who: usernames can be real names or email addresses. */
    public static String shortened(String username) {
        int first = username.offsetByCodePoints(0, 1);
        int last = username.offsetByCodePoints(username.length(), -1);
        return username.substring(0, first) + "***" + (last < first ? "" : username.substring(last));
    }
}
