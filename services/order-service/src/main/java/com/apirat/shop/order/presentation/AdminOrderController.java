package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.domain.model.OrderStatus;
import java.util.Set;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** For helping customers. Admins only look: an order belongs to its customer and its seller. */
@RestController
@PreAuthorize("hasRole('ADMIN')")
public class AdminOrderController {

    private final OrderLifecycleUseCase orders;

    public AdminOrderController(OrderLifecycleUseCase orders) {
        this.orders = orders;
    }

    /** {@code q} is the beginning of the order number or the phone number of the recipient. */
    @GetMapping("/api/v1/admin/orders")
    public OrderPageResponse<OrderDetailResponse> listOrders(
            @RequestParam(defaultValue = "") Set<OrderStatus> status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return OrderPageResponse.from(orders.listForAdmin(status, q, page, size), OrderDetailResponse::from);
    }
}
