package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.PictureStorage;
import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.port.ReviewRepository.ReviewPage;
import com.apirat.shop.catalog.application.usecase.BrowseCatalogUseCase.ProductDetail;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Only customers whose order was completed can review its products, and nobody the products of their own shop. */
public class ReviewProductUseCase {

    private final ReviewRepository reviews;
    private final BrowseCatalogUseCase catalog;
    private final PictureStorage storage;
    private final ProductNews news;
    private final ProcessedEvents processedEvents;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReviewProductUseCase(
            ReviewRepository reviews,
            BrowseCatalogUseCase catalog,
            PictureStorage storage,
            ProductNews news,
            ProcessedEvents processedEvents,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.reviews = reviews;
        this.catalog = catalog;
        this.storage = storage;
        this.news = news;
        this.processedEvents = processedEvents;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onOrderChanged(UUID eventId, OrderChangedEvent event) {
        if (event.change() != Change.COMPLETED) {
            return;
        }
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, OrderChangedEvent.TOPIC, Instant.now(clock))) {
                // Always in the same order, so that two orders with the same products do not wait for each other
                event.items().stream()
                        .map(OrderChangedEvent.Item::productId)
                        .distinct()
                        .sorted()
                        .forEach(id -> reviews.addPurchase(
                                event.customerKeycloakSub(),
                                id,
                                event.changedAt(),
                                event.changedAt().plus(RemindOfReviewsUseCase.AFTER)));
            }
            return null;
        });
    }

    public ReviewPage list(UUID productId, Integer stars, boolean withPictures, int page, int size) {
        catalog.getProduct(productId.toString());
        return reviews.findByProduct(productId, stars, withPictures, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public OwnReview findOwn(String customerKeycloakSub, UUID productId) {
        ProductDetail product = catalog.getProduct(productId.toString());
        return new OwnReview(
                mayReview(customerKeycloakSub, product),
                reviews.findByCustomer(customerKeycloakSub, productId),
                reviews.findVotes(productId, customerKeycloakSub));
    }

    /** Writes the review of this customer, or changes the one there is. The seller hears only of the first. */
    public Review write(String customerKeycloakSub, String username, UUID productId, int stars, String text) {
        ProductDetail product = catalog.getProduct(productId.toString());
        if (!mayReview(customerKeycloakSub, product)) {
            throw new BusinessConflictException(
                    "not-purchased", "Only customers who received this product can review it");
        }
        Instant now = Instant.now(clock);
        change(productId, () -> {
            boolean first =
                    reviews.findByCustomer(customerKeycloakSub, productId).isEmpty();
            reviews.save(new Review(
                    UUID.randomUUID(),
                    productId,
                    customerKeycloakSub,
                    Review.shortened(username),
                    stars,
                    text,
                    now,
                    now,
                    null,
                    null,
                    List.of(),
                    0));
            if (first) {
                news.tell(product.shop().ownerKeycloakSub(), Kind.REVIEWED, product.product(), product.shop(), now);
            }
        });
        return reviews.findByCustomer(customerKeycloakSub, productId).orElseThrow();
    }

    public void deleteOwn(String customerKeycloakSub, UUID productId) {
        reviews.findByCustomer(customerKeycloakSub, productId)
                .ifPresent(review -> change(productId, () -> reviews.delete(review.id(), Instant.now(clock))));
    }

    public void addPicture(String customerKeycloakSub, UUID productId, byte[] content) {
        PictureFile file = PictureFile.check(content);
        requireRoomForPicture(customerKeycloakSub, productId);
        StoredPicture picture = storage.save(file, true);
        change(
                productId,
                () -> reviews.addPicture(
                        requireRoomForPicture(customerKeycloakSub, productId).id(), picture, Instant.now(clock)));
    }

    public void removePicture(String customerKeycloakSub, UUID productId, UUID pictureId) {
        change(productId, () -> {
            if (!reviews.removePicture(
                    requireOwn(customerKeycloakSub, productId).id(), pictureId, Instant.now(clock))) {
                throw new ResourceNotFoundException("Picture not found");
            }
        });
    }

    /** Nobody makes their own review, or one of their own shop, more important. */
    public void setHelpful(String customerKeycloakSub, UUID productId, UUID reviewId, boolean helpful) {
        ProductDetail product = catalog.getProduct(productId.toString());
        Review review = reviews.findById(reviewId)
                .filter(found -> found.productId().equals(productId))
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        if (review.customerKeycloakSub().equals(customerKeycloakSub)
                || product.shop().ownerKeycloakSub().equals(customerKeycloakSub)) {
            throw new BusinessConflictException("own-review", "Only others can say whether a review helped them");
        }
        if (helpful) {
            reviews.addVote(reviewId, customerKeycloakSub);
        } else {
            reviews.removeVote(reviewId, customerKeycloakSub);
        }
    }

    /** The customer can review the product again only after buying it again. */
    public void deleteAsAdmin(UUID reviewId, Admin admin, String reason) {
        Review review = reviews.findById(reviewId).orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        ProductDetail product = catalog.getProduct(review.productId().toString());
        change(review.productId(), () -> {
            reviews.delete(reviewId, Instant.now(clock));
            reviews.removePurchase(review.customerKeycloakSub(), review.productId());
            actions.append(
                    admin,
                    "REVIEW_DELETED",
                    new Target(reviewId, product.product().name()),
                    reason,
                    Instant.now(clock));
        });
    }

    private Review requireRoomForPicture(String customerKeycloakSub, UUID productId) {
        Review review = requireOwn(customerKeycloakSub, productId);
        if (review.pictureIds().size() >= Review.MAX_PICTURES) {
            throw new BusinessConflictException(
                    "pictures-full", "A review can have at most %d pictures".formatted(Review.MAX_PICTURES));
        }
        return review;
    }

    private Review requireOwn(String customerKeycloakSub, UUID productId) {
        return reviews.findByCustomer(customerKeycloakSub, productId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
    }

    private boolean mayReview(String customerKeycloakSub, ProductDetail product) {
        return !product.shop().ownerKeycloakSub().equals(customerKeycloakSub)
                && reviews.hasPurchased(customerKeycloakSub, product.product().id());
    }

    private void change(UUID productId, Runnable change) {
        transactions.inTransaction(() -> {
            reviews.lockProduct(productId);
            change.run();
            reviews.refreshRating(productId);
            return null;
        });
    }

    /** {@code helpfulIds}: the reviews of others that helped this customer. */
    public record OwnReview(boolean allowed, Optional<Review> review, List<UUID> helpfulIds) {}
}
