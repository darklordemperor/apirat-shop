package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ReviewRepository.ShopReview;
import com.apirat.shop.catalog.application.port.ReviewRepository.ShopReviewPage;
import com.apirat.shop.catalog.application.usecase.ReplyToReviewUseCase;
import com.apirat.shop.catalog.presentation.ReviewController.ReviewResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/seller/reviews")
@PreAuthorize("hasAuthority('SHOP_CHAT')")
public class SellerReviewController {

    private final ReplyToReviewUseCase replies;

    public SellerReviewController(ReplyToReviewUseCase replies) {
        this.replies = replies;
    }

    @GetMapping
    public ShopReviewPageResponse list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "false") boolean unanswered,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return ShopReviewPageResponse.from(replies.list(jwt.getSubject(), unanswered, page, size));
    }

    @PutMapping("/{id}/reply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reply(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ReplyRequest request) {
        replies.reply(jwt.getSubject(), id, request.text().strip());
    }

    @DeleteMapping("/{id}/reply")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeReply(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        replies.removeReply(jwt.getSubject(), id);
    }

    public record ReplyRequest(@NotBlank @Size(max = 1000) String text) {
    }

    public record ShopReviewResponse(ReviewResponse review, String productName, String productSlug) {

        static ShopReviewResponse from(ShopReview item) {
            return new ShopReviewResponse(
                    ReviewResponse.from(item.review()), item.productName(), item.productSlug());
        }
    }

    public record ShopReviewPageResponse(
            List<ShopReviewResponse> items, int page, int size, long totalItems, long totalPages) {

        static ShopReviewPageResponse from(ShopReviewPage page) {
            return new ShopReviewPageResponse(
                    page.items().stream().map(ShopReviewResponse::from).toList(),
                    page.page(),
                    page.size(),
                    page.totalItems(),
                    Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
