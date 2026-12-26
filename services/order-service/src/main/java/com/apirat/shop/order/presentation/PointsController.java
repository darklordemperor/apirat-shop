package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.LoyaltyPoints;
import com.apirat.shop.order.application.usecase.LoyaltyPoints.Account;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PointsController {

    private final LoyaltyPoints points;

    public PointsController(LoyaltyPoints points) {
        this.points = points;
    }

    /** The balance with the latest changes. */
    @GetMapping("/api/v1/points")
    @PreAuthorize("hasRole('CUSTOMER')")
    public Account getAccount(@AuthenticationPrincipal Jwt jwt) {
        return points.getAccount(jwt.getSubject());
    }
}
