package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.usecase.ManageWishlistUseCase;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/wishlist")
@PreAuthorize("hasRole('CUSTOMER')")
public class WishlistController {

    private final ManageWishlistUseCase wishlist;

    public WishlistController(ManageWishlistUseCase wishlist) {
        this.wishlist = wishlist;
    }

    @GetMapping
    public PageResponse<ProductCardResponse> list(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return PageResponse.from(wishlist.list(jwt.getSubject(), page, size), ProductCardResponse::from);
    }

    /** For the hearts on product cards; also names products that are not shown at the moment. */
    @GetMapping("/product-ids")
    public List<UUID> listProductIds(@AuthenticationPrincipal Jwt jwt) {
        return wishlist.listProductIds(jwt.getSubject());
    }

    @PutMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId) {
        wishlist.add(jwt.getSubject(), productId);
    }

    @DeleteMapping("/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID productId) {
        wishlist.remove(jwt.getSubject(), productId);
    }
}
