package com.apirat.shop.catalog.presentation;

import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 1 catalog boundary skeleton; full category, product, and variant endpoints arrive in Phase 2.
 */
@RestController
public class CatalogBoundaryController {

    @GetMapping("/api/v1/categories")
    public List<Map<String, Object>> listPublicCategories() {
        return List.of();
    }

    @GetMapping("/api/v1/seller/products")
    @PreAuthorize("hasRole('SELLER')")
    public List<Map<String, Object>> listSellerProducts() {
        return List.of();
    }
}
