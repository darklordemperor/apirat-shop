package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Rating;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReviewRepository {

    void addPurchase(String customerKeycloakSub, UUID productId, Instant completedAt);

    boolean hasPurchased(String customerKeycloakSub, UUID productId);

    void removePurchase(String customerKeycloakSub, UUID productId);

    /** Newest first. */
    ReviewPage findByProduct(UUID productId, int page, int size);

    Optional<Review> findByCustomer(String customerKeycloakSub, UUID productId);

    Optional<Review> findById(UUID id);

    /** Newest first, of products that are not deleted. */
    ShopReviewPage findByShop(UUID shopId, boolean unansweredOnly, int page, int size);

    /** Null takes the reply away. Returns false when the review is gone. */
    boolean setReply(UUID id, String reply, Instant repliedAt);

    /** Replaces an earlier review of the same customer, which keeps its id, its first date, the reply and pictures. */
    void save(Review review);

    void addPicture(UUID id, StoredPicture picture, Instant now);

    /** Returns false when the review has no such picture. */
    boolean removePicture(UUID id, UUID pictureId, Instant now);

    /** With its pictures. */
    void delete(UUID id, Instant now);

    Rating findRating(UUID productId);

    /** Serializes changes to the reviews of a product until the transaction ends. */
    void lockProduct(UUID productId);

    /** Counts the reviews again. Call it after {@link #lockProduct}. */
    void refreshRating(UUID productId);

    record ShopReview(Review review, String productName, String productSlug) {
    }

    record ShopReviewPage(List<ShopReview> items, int page, int size, long totalItems) {
    }

    record ReviewPage(List<Review> items, int page, int size, long totalItems) {
    }
}
