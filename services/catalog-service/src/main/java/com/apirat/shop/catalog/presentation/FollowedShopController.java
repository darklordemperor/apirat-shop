package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.port.ShopFollowerRepository.FollowedShop;
import com.apirat.shop.catalog.application.usecase.FollowShopsUseCase;
import com.apirat.shop.catalog.application.usecase.RecommendProductsUseCase;
import com.apirat.shop.catalog.presentation.CatalogResponses.PageResponse;
import com.apirat.shop.catalog.presentation.CatalogResponses.ProductCardResponse;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** What one customer sees because of what they follow, wish for and bought. */
@RestController
@PreAuthorize("hasRole('CUSTOMER')")
public class FollowedShopController {

    private static final String FOLLOWED = "/api/v1/followed-shops";

    private final FollowShopsUseCase following;
    private final RecommendProductsUseCase recommendations;

    public FollowedShopController(FollowShopsUseCase following, RecommendProductsUseCase recommendations) {
        this.following = following;
        this.recommendations = recommendations;
    }

    @GetMapping(FOLLOWED)
    public List<FollowedShop> listShops(@AuthenticationPrincipal Jwt jwt) {
        return following.listShops(jwt.getSubject());
    }

    @GetMapping(FOLLOWED + "/products")
    public PageResponse<ProductCardResponse> listProducts(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return PageResponse.from(following.listProducts(jwt.getSubject(), page, size), ProductCardResponse::from);
    }

    @PutMapping(FOLLOWED + "/{shopId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void follow(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId) {
        following.follow(jwt.getSubject(), shopId);
    }

    @DeleteMapping(FOLLOWED + "/{shopId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollow(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID shopId) {
        following.unfollow(jwt.getSubject(), shopId);
    }

    @GetMapping("/api/v1/recommendations")
    public List<ProductCardResponse> recommend(@AuthenticationPrincipal Jwt jwt) {
        return recommendations.forCustomer(jwt.getSubject()).stream()
                .map(ProductCardResponse::from)
                .toList();
    }
}
