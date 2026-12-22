package com.apirat.shop.order.presentation;

import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 1 order boundary skeleton; cart, checkout saga, lifecycle, and coupons arrive in Phases 3-5.
 */
@RestController
public class OrderBoundaryController {

    @GetMapping("/api/v1/orders")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<Map<String, Object>> listCustomerOrders() {
        return List.of();
    }
}
