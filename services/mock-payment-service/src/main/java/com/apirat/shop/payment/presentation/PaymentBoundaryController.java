package com.apirat.shop.payment.presentation;

import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Phase 1 mock payment boundary skeleton; charge/refund simulation endpoints arrive in Phase 3.
 */
@RestController
public class PaymentBoundaryController {

    @GetMapping("/api/v1/payments/modes")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Map<String, Object> listSimulationModes() {
        return Map.of("supportedOutcomes", List.of("SUCCESS", "FAILURE", "TIMEOUT"));
    }
}
