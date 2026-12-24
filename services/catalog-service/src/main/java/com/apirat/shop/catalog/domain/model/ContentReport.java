package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What is wrong with something that everybody can see. All reports about the same thing are decided together.
 * {@code review} is null when the product itself is reported.
 */
public record ContentReport(
        UUID productId,
        String productName,
        String productSlug,
        String shopName,
        Review review,
        int reports,
        List<Complaint> complaints,
        Instant firstReportedAt
) {

    public enum Category { FAKE, PROHIBITED, MISLEADING, OFFENSIVE, SPAM, OTHER }

    /** {@code text} can be empty. */
    public record Complaint(Category category, String text) {
    }

    /** {@code reviewId} is null for the product itself. */
    public record Target(UUID productId, UUID reviewId) {
    }
}
