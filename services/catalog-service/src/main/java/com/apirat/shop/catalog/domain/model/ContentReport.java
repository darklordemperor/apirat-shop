package com.apirat.shop.catalog.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What is wrong with something that everybody can see. All reports about the same thing are decided together.
 * {@code review} and {@code question} are null when the product itself is reported.
 */
public record ContentReport(
        UUID productId,
        String productName,
        String productSlug,
        String shopName,
        Review review,
        Question question,
        int reports,
        List<Complaint> complaints,
        Instant firstReportedAt) {

    public enum Category {
        FAKE,
        PROHIBITED,
        MISLEADING,
        OFFENSIVE,
        SPAM,
        OTHER
    }

    /** {@code text} can be empty. */
    public record Complaint(Category category, String text) {}

    /** Both other ids are null for the product itself, and never given together. */
    public record Target(UUID productId, UUID reviewId, UUID questionId) {

        public UUID id() {
            if (reviewId != null) {
                return reviewId;
            }
            return questionId != null ? questionId : productId;
        }
    }
}
