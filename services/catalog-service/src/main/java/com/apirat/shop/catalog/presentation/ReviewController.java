package com.apirat.shop.catalog.presentation;

import static com.apirat.shop.support.web.AdminActionController.adminOf;

import com.apirat.shop.catalog.application.port.ReviewRepository.ReviewPage;
import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import com.apirat.shop.catalog.application.usecase.ReviewProductUseCase;
import com.apirat.shop.catalog.application.usecase.ReviewProductUseCase.OwnReview;
import com.apirat.shop.catalog.domain.model.PictureFile;
import com.apirat.shop.catalog.domain.model.Review;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ReviewController {

    private static final String OF_PRODUCT = "/api/v1/products/{productId}/reviews";

    private final ReviewProductUseCase reviews;

    public ReviewController(ReviewProductUseCase reviews) {
        this.reviews = reviews;
    }

    /** Public. */
    @GetMapping(OF_PRODUCT)
    public ReviewPageResponse list(
            @PathVariable UUID productId,
            @RequestParam(required = false) @Min(1) @Max(5) Integer stars,
            @RequestParam(defaultValue = "false") boolean pictures,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ReviewPageResponse.from(reviews.list(productId, stars, pictures, page, size));
    }

    @GetMapping(OF_PRODUCT + "/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OwnReviewResponse getOwn(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId) {
        OwnReview own = reviews.findOwn(jwt.getSubject(), productId);
        return new OwnReviewResponse(
                own.allowed(), own.review().map(ReviewResponse::from).orElse(null), own.helpfulIds());
    }

    @PutMapping(OF_PRODUCT + "/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ReviewResponse write(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, @Valid @RequestBody ReviewRequest request) {
        String username = jwt.getClaimAsString("preferred_username");
        return ReviewResponse.from(reviews.write(
                jwt.getSubject(),
                username == null || username.isBlank() ? jwt.getSubject() : username,
                productId,
                request.stars(),
                request.text() == null ? "" : request.text().strip()));
    }

    @DeleteMapping(OF_PRODUCT + "/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOwn(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId) {
        reviews.deleteOwn(jwt.getSubject(), productId);
    }

    @PostMapping(
            path = OF_PRODUCT + "/mine/pictures",
            consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, "image/webp"})
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addPicture(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, InputStream body)
            throws IOException {
        reviews.addPicture(jwt.getSubject(), productId, body.readNBytes(PictureFile.MAX_BYTES + 1));
    }

    @DeleteMapping(OF_PRODUCT + "/mine/pictures/{pictureId}")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removePicture(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, @PathVariable UUID pictureId) {
        reviews.removePicture(jwt.getSubject(), productId, pictureId);
    }

    @PutMapping(OF_PRODUCT + "/{reviewId}/helpful")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markHelpful(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, @PathVariable UUID reviewId) {
        reviews.setHelpful(jwt.getSubject(), productId, reviewId, true);
    }

    @DeleteMapping(OF_PRODUCT + "/{reviewId}/helpful")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unmarkHelpful(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId, @PathVariable UUID reviewId) {
        reviews.setHelpful(jwt.getSubject(), productId, reviewId, false);
    }

    @DeleteMapping("/api/v1/admin/reviews/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody DeleteReviewRequest request) {
        reviews.deleteAsAdmin(id, adminOf(jwt), request.reason());
    }

    public record ReviewRequest(
            @NotNull @Min(1) @Max(5) Integer stars,
            @Size(max = 1000) String text) {}

    public record DeleteReviewRequest(
            @NotBlank @Size(max = 500) String reason) {}

    /** {@code allowed}: this customer received the product and may write or change a review. */
    public record OwnReviewResponse(boolean allowed, ReviewResponse review, List<UUID> helpfulIds) {}

    public record ReviewResponse(
            UUID id,
            String reviewerName,
            int stars,
            String text,
            Instant createdAt,
            Instant updatedAt,
            String sellerReply,
            Instant sellerRepliedAt,
            List<String> imageUrls,
            int helpfulCount) {

        static ReviewResponse from(Review review) {
            return new ReviewResponse(
                    review.id(),
                    review.reviewerName(),
                    review.stars(),
                    review.text(),
                    review.createdAt(),
                    review.updatedAt(),
                    review.sellerReply(),
                    review.sellerRepliedAt(),
                    review.pictureIds().stream()
                            .map(id -> ManageSellerCatalogUseCase.PICTURE_PATH + id)
                            .toList(),
                    review.helpfulCount());
        }
    }

    /**
     * {@code totalItems} fits the filter; {@code starCounts} (with 1 star, 2 stars, and so on) and {@code pictureCount}
     * are about all reviews of the product.
     */
    public record ReviewPageResponse(
            List<ReviewResponse> items,
            int page,
            int size,
            long totalItems,
            long totalPages,
            List<Long> starCounts,
            long pictureCount) {

        static ReviewPageResponse from(ReviewPage page) {
            return new ReviewPageResponse(
                    page.items().stream().map(ReviewResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()),
                    page.counts().byStars(),
                    page.counts().withPictures());
        }
    }
}
