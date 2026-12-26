package com.apirat.shop.order.presentation;

import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.order.application.port.OrderRepository.OrderFilter;
import com.apirat.shop.order.application.usecase.ExchangeOrderUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.application.usecase.ReturnOrderUseCase;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.order.presentation.SellerOrderController.ShipmentRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/orders")
@PreAuthorize("hasRole('CUSTOMER')")
public class OrderController {

    private final OrderLifecycleUseCase orders;
    private final ReturnOrderUseCase returns;
    private final ExchangeOrderUseCase exchanges;

    public OrderController(OrderLifecycleUseCase orders, ReturnOrderUseCase returns, ExchangeOrderUseCase exchanges) {
        this.orders = orders;
        this.returns = returns;
        this.exchanges = exchanges;
    }

    @GetMapping
    public OrderPageResponse<OrderResponse> listOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") Set<OrderStatus> status,
            @RequestParam(required = false) String number,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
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
            @RequestBody(required = false) CancelRequest request) {
        RefundOutcome outcome = request == null || request.simulatedRefundOutcome() == null
                ? RefundOutcome.SUCCESS
                : request.simulatedRefundOutcome();
        boolean refundToWallet = request != null && Boolean.TRUE.equals(request.refundToWallet());
        return OrderResponse.from(orders.cancel(jwt.getSubject(), id, outcome, refundToWallet));
    }

    /** Only for a shipped order that is not confirmed yet. The seller answers it. */
    @PostMapping("/{id}/return")
    public OrderResponse requestReturn(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ReturnOrderRequest request) {
        return OrderResponse.from(returns.request(
                jwt.getSubject(),
                id,
                UnitsRequest.sum(request.items()),
                request.reason().strip(),
                Objects.requireNonNullElse(request.simulatedRefundOutcome(), RefundOutcome.SUCCESS),
                Boolean.TRUE.equals(request.refundToWallet())));
    }

    /** Another variant of the same product instead. Only for a shipped order that is not confirmed yet. */
    @PostMapping("/{id}/exchange")
    public OrderResponse requestExchange(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ExchangeRequest request) {
        return OrderResponse.from(exchanges.request(
                jwt.getSubject(),
                id,
                request.variantId(),
                request.replacementVariantId(),
                request.reason().strip()));
    }

    /** After the exchange was accepted. */
    @PutMapping("/{id}/exchange/shipment")
    public OrderResponse sendBackForExchange(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody ReturnShipmentRequest request) {
        return OrderResponse.from(exchanges.sendBack(jwt.getSubject(), id, request.toShipment()));
    }

    /** After the return was accepted, so the seller can follow the parcel. */
    @PutMapping("/{id}/return/shipment")
    public OrderResponse sendBack(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody ReturnShipmentRequest request) {
        return OrderResponse.from(returns.sendBack(jwt.getSubject(), id, request.toShipment()));
    }

    /** All units of {@code variantId} are exchanged. */
    public record ExchangeRequest(
            @NotNull UUID variantId,
            @NotNull UUID replacementVariantId,
            @NotBlank @Size(max = 500) String reason) {}

    public record ReturnShipmentRequest(
            @NotNull Carrier carrier,

            @NotNull
            @Pattern(regexp = ShipmentRequest.TRACKING_NUMBER, message = ShipmentRequest.TRACKING_NUMBER_MESSAGE)
            String trackingNumber) {
        @AssertTrue(message = "must be a carrier")
        boolean isSentByACarrier() {
            return carrier != Carrier.SHOP;
        }

        Shipment toShipment() {
            return new Shipment(carrier, trackingNumber.toUpperCase(Locale.ROOT));
        }
    }

    /**
     * Without {@code items} the whole order goes back. What is said about the refund in {@link CancelRequest} is true
     * here too.
     */
    public record ReturnOrderRequest(
            @NotBlank @Size(max = 500) String reason,
            @Size(max = 100) List<@Valid @NotNull UnitsRequest> items,
            RefundOutcome simulatedRefundOutcome,
            Boolean refundToWallet) {}

    /**
     * Both are optional: which provider result to simulate (SUCCESS when left out), and whether the money goes to the
     * wallet of the customer instead of back the way it was paid. An order paid by wallet always goes there.
     */
    public record CancelRequest(RefundOutcome simulatedRefundOutcome, Boolean refundToWallet) {}
}
