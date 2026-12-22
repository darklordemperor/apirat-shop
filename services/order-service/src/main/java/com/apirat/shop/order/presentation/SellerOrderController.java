package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.port.OrderRepository.Earnings;
import com.apirat.shop.order.application.port.OrderRepository.OrderFilter;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ShippingAddress;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/seller/orders")
@PreAuthorize("hasRole('SELLER')")
public class SellerOrderController {

    private final OrderLifecycleUseCase orders;
    private final OrderDeadlines deadlines;

    public SellerOrderController(OrderLifecycleUseCase orders, OrderDeadlines deadlines) {
        this.orders = orders;
        this.deadlines = deadlines;
    }

    @GetMapping
    public OrderPageResponse<SellerOrderResponse> listOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") Set<OrderStatus> status,
            @RequestParam(required = false) String number,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return OrderPageResponse.from(
                orders.listForSeller(jwt.getSubject(), new OrderFilter(status, number), page, size), this::toResponse);
    }

    @GetMapping("/pending-earnings")
    public Earnings getPendingEarnings(@AuthenticationPrincipal Jwt jwt) {
        return orders.getPendingEarnings(jwt.getSubject());
    }

    @PostMapping("/{id}/ship")
    public SellerOrderResponse ship(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return toResponse(orders.ship(jwt.getSubject(), id));
    }

    private SellerOrderResponse toResponse(Order order) {
        boolean inDelivery = order.status() == OrderStatus.PAID || order.status() == OrderStatus.SHIPPED;
        return new SellerOrderResponse(
                OrderResponse.from(order), inDelivery ? order.shippingAddress() : null, deadlines.of(order));
    }

    /**
     * {@code shipTo} is the customer's personal data, so sellers get it only while they need it to deliver.
     * {@code deadline} is when the platform cancels an unshipped or completes a shipped order.
     */
    public record SellerOrderResponse(OrderResponse order, ShippingAddress shipTo, Instant deadline) {
    }
}
