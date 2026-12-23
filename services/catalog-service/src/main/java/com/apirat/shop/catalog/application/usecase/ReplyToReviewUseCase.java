package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.application.port.ReviewRepository.ShopReviewPage;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Sellers answer the reviews of their own products, once each. The answer is public and can be changed. */
public class ReplyToReviewUseCase {

    private final ReviewRepository reviews;
    private final ManageSellerCatalogUseCase sellerCatalog;
    private final ProductNews news;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReplyToReviewUseCase(
            ReviewRepository reviews,
            ManageSellerCatalogUseCase sellerCatalog,
            ProductNews news,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.reviews = reviews;
        this.sellerCatalog = sellerCatalog;
        this.news = news;
        this.transactions = transactions;
        this.clock = clock;
    }

    public ShopReviewPage list(String sellerSub, boolean unansweredOnly, int page, int size) {
        Shop shop = sellerCatalog.getShop(sellerSub);
        return reviews.findByShop(shop.id(), unansweredOnly, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    /** The customer hears only of the first reply. */
    public void reply(String sellerSub, UUID reviewId, String text) {
        change(sellerSub, reviewId, text);
    }

    public void removeReply(String sellerSub, UUID reviewId) {
        change(sellerSub, reviewId, null);
    }

    private void change(String sellerSub, UUID reviewId, String text) {
        transactions.inTransaction(() -> {
            Shop shop = sellerCatalog.requireActiveShop(sellerSub);
            Review review = reviews.findById(reviewId).orElseThrow(ReplyToReviewUseCase::notFound);
            Product product = sellerCatalog.getProduct(sellerSub, review.productId());
            Instant now = Instant.now(clock);
            if (!reviews.setReply(reviewId, text, now)) {
                throw notFound();
            }
            if (text != null && review.sellerReply() == null) {
                news.tell(review.customerKeycloakSub(), Kind.REVIEW_REPLIED, product, shop, now);
            }
            return null;
        });
    }

    private static ResourceNotFoundException notFound() {
        return new ResourceNotFoundException("Review not found");
    }
}
