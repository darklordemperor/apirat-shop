package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.port.OrderRepository.OrderFilter;
import com.apirat.shop.order.application.port.SalesReport.OrderRow;
import com.apirat.shop.order.application.port.SellerEarnings.Earnings;
import com.apirat.shop.order.application.usecase.ExchangeOrderUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import com.apirat.shop.order.application.usecase.ReturnOrderUseCase;
import com.apirat.shop.order.application.usecase.SellerSalesUseCase;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.Gift;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.order.domain.model.ShippingAddress;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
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
@RequestMapping("/api/v1/seller/orders")
@PreAuthorize("hasAuthority('SHOP_ORDERS')")
public class SellerOrderController {

    private static final Set<OrderStatus> IN_DELIVERY =
            Set.of(OrderStatus.PAID, OrderStatus.SHIPPED, OrderStatus.EXCHANGE_ACCEPTED);

    private final OrderLifecycleUseCase orders;
    private final ReturnOrderUseCase returns;
    private final ExchangeOrderUseCase exchanges;
    private final SellerSalesUseCase sales;
    private final OrderDeadlines deadlines;

    public SellerOrderController(
            OrderLifecycleUseCase orders,
            ReturnOrderUseCase returns,
            ExchangeOrderUseCase exchanges,
            SellerSalesUseCase sales,
            OrderDeadlines deadlines) {
        this.orders = orders;
        this.returns = returns;
        this.exchanges = exchanges;
        this.sales = sales;
        this.deadlines = deadlines;
    }

    @GetMapping
    public OrderPageResponse<SellerOrderResponse> listOrders(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "") Set<OrderStatus> status,
            @RequestParam(required = false) String number,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return OrderPageResponse.from(
                orders.listForSeller(jwt.getSubject(), new OrderFilter(status, number), page, size), this::toResponse);
    }

    @GetMapping("/to-ship")
    public OrderPageResponse<SellerOrderResponse> listToShip(@AuthenticationPrincipal Jwt jwt) {
        return OrderPageResponse.from(orders.listToShip(jwt.getSubject()), this::toResponse);
    }

    @GetMapping("/pending-earnings")
    @PreAuthorize("hasAuthority('SHOP_REPORTS')")
    public Earnings getPendingEarnings(@AuthenticationPrincipal Jwt jwt) {
        return orders.getPendingEarnings(jwt.getSubject());
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('SHOP_REPORTS')")
    public SellerSalesUseCase.Summary getSalesSummary(
            @AuthenticationPrincipal Jwt jwt, @RequestParam(defaultValue = "30") int days) {
        return sales.summarize(jwt.getSubject(), days);
    }

    /** For the products that catalog-service names as seen most. */
    @GetMapping("/interest")
    @PreAuthorize("hasAuthority('SHOP_REPORTS')")
    public SellerSalesUseCase.Interest getInterest(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(defaultValue = "30") int days,
            @RequestParam(defaultValue = "") @Size(max = 50) List<UUID> productIds) {
        return sales.findInterest(jwt.getSubject(), productIds, days);
    }

    @GetMapping("/report")
    @PreAuthorize("hasAuthority('SHOP_REPORTS')")
    public List<OrderRow> getReport(
            @AuthenticationPrincipal Jwt jwt, @RequestParam LocalDate from, @RequestParam LocalDate to) {
        return sales.listOrders(jwt.getSubject(), from, to);
    }

    @PostMapping("/{id}/ship")
    public SellerOrderResponse ship(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ShipmentRequest request) {
        return toResponse(orders.ship(jwt.getSubject(), id, request.toShipment()));
    }

    /** Corrects a shipped order. */
    @PutMapping("/{id}/shipment")
    public SellerOrderResponse correctShipment(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ShipmentRequest request) {
        return toResponse(orders.correctShipment(jwt.getSubject(), id, request.toShipment()));
    }

    /** Only for an order that is paid on delivery, after its parcel came back. */
    @PostMapping("/{id}/not-accepted")
    public SellerOrderResponse markNotAccepted(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return toResponse(orders.markNotAccepted(jwt.getSubject(), id));
    }

    /** Refunds the customer. The units do not go back on sale by themselves, see {@link #restock}. */
    @PostMapping("/{id}/return/accept")
    public SellerOrderResponse acceptReturn(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return toResponse(returns.accept(jwt.getSubject(), id));
    }

    /** Once per order, for the returned units that can be sold again. */
    @PostMapping("/{id}/return/restock")
    public SellerOrderResponse restock(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody RestockRequest request) {
        return toResponse(returns.restock(jwt.getSubject(), id, UnitsRequest.sum(request.items())));
    }

    /** An admin decides then. */
    @PostMapping("/{id}/return/refuse")
    public SellerOrderResponse refuseReturn(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody RefuseReturnRequest request) {
        return toResponse(returns.refuse(jwt.getSubject(), id, request.reason().strip()));
    }

    @PostMapping("/{id}/exchange/accept")
    public SellerOrderResponse acceptExchange(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return toResponse(exchanges.accept(jwt.getSubject(), id));
    }

    /** The customer can still ask for their money. */
    @PostMapping("/{id}/exchange/refuse")
    public SellerOrderResponse refuseExchange(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody RefuseReturnRequest request) {
        return toResponse(
                exchanges.refuse(jwt.getSubject(), id, request.reason().strip()));
    }

    @PostMapping("/{id}/exchange/ship")
    public SellerOrderResponse shipReplacement(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ReplacementRequest request) {
        return toResponse(exchanges.shipReplacement(
                jwt.getSubject(), id, request.shipment().toShipment(), Boolean.TRUE.equals(request.restock())));
    }

    private SellerOrderResponse toResponse(Order order) {
        boolean inDelivery = IN_DELIVERY.contains(order.status());
        return new SellerOrderResponse(
                OrderResponse.from(order),
                inDelivery ? order.shippingAddress() : null,
                inDelivery ? order.gift() : null,
                deadlines.of(order));
    }

    public record RestockRequest(@NotEmpty @Size(max = 100) List<@Valid @NotNull UnitsRequest> items) {}

    /** {@code restock}: the units that came back go on sale again. */
    public record ReplacementRequest(@NotNull @Valid ShipmentRequest shipment, Boolean restock) {}

    public record RefuseReturnRequest(
            @NotBlank @Size(max = 500) String reason) {}

    public record ShipmentRequest(
            @NotNull Carrier carrier,

            @Pattern(regexp = TRACKING_NUMBER, message = TRACKING_NUMBER_MESSAGE)
            String trackingNumber) {
        static final String TRACKING_NUMBER = "[A-Za-z0-9-]{6,30}";
        static final String TRACKING_NUMBER_MESSAGE = "must be 6 to 30 letters, digits or dashes";

        @AssertTrue(message = "is required unless the shop delivers itself")
        boolean isTrackingNumberGiven() {
            return trackingNumber != null || carrier == Carrier.SHOP;
        }

        Shipment toShipment() {
            return new Shipment(carrier, trackingNumber == null ? null : trackingNumber.toUpperCase(Locale.ROOT));
        }
    }

    /**
     * {@code shipTo} is the customer's personal data, so sellers get it only while they need it to deliver.
     * The same goes for the {@code gift}, which is null unless the goods are a present.
     * {@code deadline} is when the platform cancels an unshipped order, completes a shipped one, accepts a return or
     * ends an exchange.
     */
    public record SellerOrderResponse(OrderResponse order, ShippingAddress shipTo, Gift gift, Instant deadline) {}
}
