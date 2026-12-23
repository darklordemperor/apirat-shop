package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** For other services: the gateway does not route {@code /internal}. */
@RestController
public class InternalOrderController {

    private final OrderLifecycleUseCase orders;

    public InternalOrderController(OrderLifecycleUseCase orders) {
        this.orders = orders;
    }

    /** Of the customer who asks to delete the account. */
    @GetMapping("/internal/v1/orders/open/count")
    public CountResponse countOpen(@AuthenticationPrincipal Jwt jwt) {
        return new CountResponse(orders.countOpen(jwt.getSubject()));
    }

    public record CountResponse(int count) {
    }
}
