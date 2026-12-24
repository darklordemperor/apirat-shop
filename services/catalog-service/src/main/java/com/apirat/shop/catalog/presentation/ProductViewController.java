package com.apirat.shop.catalog.presentation;

import com.apirat.shop.catalog.application.usecase.CountProductViewsUseCase;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ProductViewController {

    private final CountProductViewsUseCase views;

    public ProductViewController(CountProductViewsUseCase views) {
        this.views = views;
    }

    /** Public: the page of a product was opened in a browser. Nothing about the visitor is kept. */
    @PostMapping("/api/v1/products/{id}/views")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void count(@PathVariable UUID id) {
        views.count(id);
    }

    @GetMapping("/api/v1/seller/products/views")
    @PreAuthorize("hasAuthority('SHOP_REPORTS')")
    public CountProductViewsUseCase.Summary summarize(
            @AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "30") int days) {
        return views.summarize(jwt.getSubject(), days);
    }
}
