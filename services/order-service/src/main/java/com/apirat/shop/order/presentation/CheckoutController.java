package com.apirat.shop.order.presentation;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.order.application.port.CheckoutRepository.OrderPage;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.CheckoutUseCase.PlaceCommand;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ShippingAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('CUSTOMER')")
public class CheckoutController {

    private final CheckoutUseCase checkouts;

    public CheckoutController(CheckoutUseCase checkouts) {
        this.checkouts = checkouts;
    }

    /** Accepted, not finished: poll the checkout until stock is reserved and it can be paid. */
    @PostMapping("/api/v1/checkout")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CheckoutResponse placeCheckout(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
            @Valid @RequestBody CheckoutRequest request
    ) {
        return CheckoutResponse.from(checkouts.place(jwt.getSubject(), idempotencyKey, request.toCommand()));
    }

    @GetMapping("/api/v1/checkout/{id}")
    public CheckoutResponse getCheckout(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return CheckoutResponse.from(checkouts.getCheckout(jwt.getSubject(), id));
    }

    @GetMapping("/api/v1/orders")
    public OrderPageResponse listOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return OrderPageResponse.from(checkouts.listOrders(jwt.getSubject(), page, size));
    }

    public record CheckoutRequest(
            @NotEmpty @Size(max = CartLine.MAX_LINES) Set<@NotNull UUID> variantIds,
            @NotNull @PositiveOrZero BigDecimal expectedTotal,
            @NotBlank @Size(max = 100) String recipientName,
            @NotNull @Pattern(regexp = "^\\+?[0-9][0-9 -]{7,18}$", message = "must be a valid phone number")
            String phone,
            @NotBlank @Size(max = 500) String address
    ) {
        PlaceCommand toCommand() {
            return new PlaceCommand(variantIds, expectedTotal, new ShippingAddress(recipientName, phone, address));
        }
    }

    public record CheckoutResponse(
            UUID id,
            OrderStatus status,
            CancelReason cancelReason,
            BigDecimal merchandiseTotal,
            BigDecimal shippingTotal,
            BigDecimal grandTotal,
            String recipientName,
            String phone,
            String address,
            Instant paymentExpiresAt,
            Instant createdAt,
            List<OrderResponse> orders
    ) {
        static CheckoutResponse from(Checkout checkout) {
            return new CheckoutResponse(
                    checkout.id(),
                    checkout.status(),
                    checkout.cancelReason(),
                    checkout.merchandiseTotal(),
                    checkout.shippingTotal(),
                    checkout.grandTotal(),
                    checkout.shippingAddress().recipientName(),
                    checkout.shippingAddress().phone(),
                    checkout.shippingAddress().address(),
                    checkout.paymentExpiresAt(),
                    checkout.createdAt(),
                    checkout.orders().stream().map(OrderResponse::from).toList());
        }
    }

    public record OrderResponse(
            UUID id,
            UUID checkoutId,
            UUID shopId,
            String shopName,
            OrderStatus status,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal total,
            Instant createdAt,
            List<OrderItem> items
    ) {
        static OrderResponse from(Order order) {
            return new OrderResponse(order.id(), order.checkoutId(), order.shopId(), order.shopName(), order.status(),
                    order.subtotal(), order.shippingFee(), order.total(), order.createdAt(), order.items());
        }
    }

    public record OrderPageResponse(
            List<OrderResponse> items,
            int page,
            int size,
            long totalItems,
            long totalPages
    ) {
        static OrderPageResponse from(OrderPage page) {
            return new OrderPageResponse(
                    page.items().stream().map(OrderResponse::from).toList(),
                    page.page(), page.size(), page.totalItems(), Math.ceilDiv(page.totalItems(), page.size()));
        }
    }
}
