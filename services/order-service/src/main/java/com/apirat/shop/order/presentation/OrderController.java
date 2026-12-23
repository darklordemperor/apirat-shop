package com.apirat.shop.order.presentation;

import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.order.application.port.OrderRepository.OrderFilter;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.domain.model.OrderStatus;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
@PreAuthorize("hasRole('CUSTOMER')")
public class OrderController {

    private final OrderLifecycleUseCase orders;

    public OrderController(OrderLifecycleUseCase orders) {
        this.orders = orders;
    }

    @GetMapping
    public OrderPageResponse<OrderResponse> listOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") Set<OrderStatus> status,
            @RequestParam(required = false) String number,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return OrderPageResponse.from(
                orders.listForCustomer(jwt.getSubject(), new OrderFilter(status, number), page, size),
                OrderResponse::from);
    }

    /** With the address, for the receipt. */
    @GetMapping("/{id}")
    public OrderDetailResponse getOrder(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return OrderDetailResponse.from(orders.getForCustomer(jwt.getSubject(), id));
    }

    @PostMapping("/{id}/complete")
    public OrderResponse confirmReceived(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return OrderResponse.from(orders.confirmReceived(jwt.getSubject(), id));
    }

    /** The refund follows asynchronously, see {@code refundStatus}. */
    @PostMapping("/{id}/cancel")
    public OrderResponse cancel(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @RequestBody(required = false) CancelRequest request
    ) {
        RefundOutcome outcome = request == null || request.simulatedRefundOutcome() == null
                ? RefundOutcome.SUCCESS
                : request.simulatedRefundOutcome();
        boolean refundToWallet = request != null && Boolean.TRUE.equals(request.refundToWallet());
        return OrderResponse.from(orders.cancel(jwt.getSubject(), id, outcome, refundToWallet));
    }

    /**
     * Both are optional: which provider result to simulate (SUCCESS when left out), and whether the money goes to the
     * wallet of the customer instead of back the way it was paid. An order paid by wallet always goes there.
     */
    public record CancelRequest(RefundOutcome simulatedRefundOutcome, Boolean refundToWallet) {
    }
}
