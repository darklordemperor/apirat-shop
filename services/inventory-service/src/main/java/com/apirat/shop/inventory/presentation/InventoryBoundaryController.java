package com.apirat.shop.inventory.presentation;

import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 1 inventory boundary skeleton; stock per variant and reservations arrive in Phase 3.
 */
@RestController
public class InventoryBoundaryController {

    @GetMapping("/api/v1/seller/inventory")
    @PreAuthorize("hasRole('SELLER')")
    public List<Map<String, Object>> listSellerStock() {
        return List.of();
    }
}
