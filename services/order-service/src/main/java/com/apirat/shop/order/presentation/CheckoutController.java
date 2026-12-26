package com.apirat.shop.order.presentation;

import com.apirat.shop.contracts.http.HttpHeaderNames;
import com.apirat.shop.contracts.validation.ThaiPhoneNumber;
import com.apirat.shop.contracts.validation.ThaiPostalCode;
import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.CheckoutUseCase.DeliveryWish;
import com.apirat.shop.order.application.usecase.CheckoutUseCase.PlaceCommand;
import com.apirat.shop.order.application.usecase.CheckoutUseCase.Preview;
import com.apirat.shop.order.domain.model.BundleKind;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.CashPolicy;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.CouponIssuer;
import com.apirat.shop.order.domain.model.CouponSelection;
import com.apirat.shop.order.domain.model.CouponType;
import com.apirat.shop.order.domain.model.Gift;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.Quote;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.order.domain.model.ShippingZone;
import com.apirat.shop.order.domain.model.ShopLines;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@PreAuthorize("hasRole('CUSTOMER')")
public class CheckoutController {

    /** One product and one shipping coupon. */
    private static final int MAX_COUPONS = 2;

    private static final int MAX_PREVIEWED_COUPONS = 5;

    private final CheckoutUseCase checkouts;

    public CheckoutController(CheckoutUseCase checkouts) {
        this.checkouts = checkouts;
    }

    /** Accepted, not finished: poll the checkout until stock is reserved and it can be paid, or is paid on delivery. */
    @PostMapping("/api/v1/checkout")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public CheckoutResponse placeCheckout(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(HttpHeaderNames.IDEMPOTENCY_KEY) @Size(min = 8, max = 128) String idempotencyKey,
            @Valid @RequestBody CheckoutRequest request) {
        return CheckoutResponse.from(checkouts.place(jwt.getSubject(), idempotencyKey, request.toCommand()));
    }

    /** Reads only: prices the selection with the requested coupons and explains those that do not apply. */
    @PostMapping("/api/v1/checkout/preview")
    public PreviewResponse preview(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreviewRequest request) {
        return PreviewResponse.from(checkouts.preview(
                jwt.getSubject(),
                request.variantIds(),
                orNone(request.couponCodes()),
                Boolean.TRUE.equals(request.usePoints()),
                wish(request.postalCode(), request.carriers(), request.apart())));
    }

    /**
     * Reads only: the coupons that this customer can use for the selection, the biggest discount first. The coupons
     * and points of the request make no difference.
     */
    @PostMapping("/api/v1/checkout/coupons")
    public List<UsableCoupon> listUsableCoupons(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PreviewRequest request) {
        return checkouts
                .findUsableCoupons(
                        jwt.getSubject(),
                        request.variantIds(),
                        wish(request.postalCode(), request.carriers(), request.apart()))
                .stream()
                .map(UsableCoupon::from)
                .toList();
    }

    @GetMapping("/api/v1/checkout/{id}")
    public CheckoutResponse getCheckout(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return CheckoutResponse.from(checkouts.getCheckout(jwt.getSubject(), id));
    }

    /** Only before payment. A paid order is cancelled with {@code POST /api/v1/orders/{id}/cancel}. */
    @PostMapping("/api/v1/checkout/{id}/cancel")
    public CheckoutResponse cancelCheckout(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return CheckoutResponse.from(checkouts.cancel(jwt.getSubject(), id));
    }

    /** The seller puts the message into the parcel, and leaves the prices out if the customer wants that. */
    public record GiftRequest(@Size(max = 300) String message, Boolean hidePrices) {}

    /** {@code gift} is null unless the goods are a present. */
    public record CheckoutRequest(
            @NotEmpty @Size(max = CartLine.MAX_LINES) Set<@NotNull UUID> variantIds,
            @Size(max = MAX_COUPONS) List<@NotBlank @Size(max = 20) String> couponCodes,
            @NotNull @PositiveOrZero BigDecimal expectedTotal,
            Boolean usePoints,
            @NotBlank @Size(max = 100) String recipientName,

            @NotNull @Pattern(regexp = ThaiPhoneNumber.PATTERN, message = ThaiPhoneNumber.MESSAGE)
            String phone,

            @NotBlank @Size(max = 500) String address,

            @NotNull @Pattern(regexp = ThaiPostalCode.PATTERN, message = ThaiPostalCode.MESSAGE)
            String postalCode,

            @Size(max = CartLine.MAX_LINES) Map<UUID, @NotNull Carrier> carriers,
            @Size(max = CartLine.MAX_LINES) Set<@NotNull UUID> apart,
            @Valid GiftRequest gift,
            Boolean cashOnDelivery) {
        PlaceCommand toCommand() {
            return new PlaceCommand(
                    variantIds,
                    orNone(couponCodes),
                    expectedTotal,
                    Boolean.TRUE.equals(usePoints),
                    ShippingAddress.of(recipientName, phone, address, postalCode),
                    wish(postalCode, carriers, apart),
                    gift == null ? null : new Gift(gift.message(), Boolean.TRUE.equals(gift.hidePrices())),
                    Boolean.TRUE.equals(cashOnDelivery));
        }
    }

    /**
     * {@code couponCodes} may name more coupons than can be combined; the first of each type wins. Without a postal code
     * the fees are those for Bangkok.
     */
    public record PreviewRequest(
            @NotEmpty @Size(max = CartLine.MAX_LINES) Set<@NotNull UUID> variantIds,
            @Size(max = MAX_PREVIEWED_COUPONS) List<@NotBlank @Size(max = 20) String> couponCodes,
            Boolean usePoints,

            @Pattern(regexp = ThaiPostalCode.PATTERN, message = ThaiPostalCode.MESSAGE)
            String postalCode,

            @Size(max = CartLine.MAX_LINES) Map<UUID, @NotNull Carrier> carriers,
            @Size(max = CartLine.MAX_LINES) Set<@NotNull UUID> apart) {}

    /**
     * {@code merchandiseTotal} is already without what the {@code bundles} took off. {@code cashRefusal} says why the
     * customer cannot pay on delivery, and is null when they can.
     */
    public record PreviewResponse(
            BigDecimal merchandiseTotal,
            BigDecimal shippingTotal,
            BigDecimal productDiscount,
            BigDecimal shippingDiscount,
            BigDecimal pointsDiscount,
            BigDecimal grandTotal,
            PointsPreview points,
            List<ShopPreview> shops,
            List<AppliedCoupon> appliedCoupons,
            List<CouponSelection.Removed> removedCoupons,
            List<PricedLine.BundleShare> bundles,
            List<BundleHintResponse> bundleHints,
            CashPolicy.Refusal cashRefusal) {
        static PreviewResponse from(Preview preview) {
            Quote quote = preview.quote();
            return new PreviewResponse(
                    quote.merchandiseTotal(),
                    quote.shippingTotal(),
                    quote.productDiscount(),
                    quote.shippingDiscount(),
                    quote.pointsDiscount(),
                    quote.grandTotal(),
                    new PointsPreview(preview.pointsBalance(), preview.usablePoints(), quote.pointsEarned()),
                    quote.shops().stream().map(ShopPreview::from).toList(),
                    quote.coupons().stream().map(AppliedCoupon::from).toList(),
                    preview.removed(),
                    quote.bundles(),
                    preview.bundleHints().stream().map(BundleHintResponse::from).toList(),
                    preview.cashRefusal());
        }
    }

    /** {@code earned} is what the customer gets for receiving the orders. */
    public record PointsPreview(int balance, int usable, int earned) {}

    /** A bundle that the customer would get for a little more: {@code missing} units, or products of a set. */
    public record BundleHintResponse(UUID shopId, String name, BundleKind kind, int percent, int missing) {
        static BundleHintResponse from(CheckoutUseCase.BundleHint hint) {
            return new BundleHintResponse(
                    hint.bundle().shopId(),
                    hint.bundle().name(),
                    hint.bundle().kind(),
                    hint.bundle().percent(),
                    hint.missing());
        }
    }

    /** {@code shipsOn} is null when the shop has everything, {@code parcels} unless it has only a part. */
    public record ShopPreview(
            UUID shopId,
            String shopName,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal productDiscount,
            BigDecimal shippingDiscount,
            BigDecimal total,
            int weightGrams,
            LocalDate shipsOn,
            Carrier carrier,
            List<CarrierFee> carriers,
            ParcelChoice parcels) {
        static ShopPreview from(Quote.ShopQuote shop) {
            return new ShopPreview(
                    shop.lines().shopId(),
                    shop.lines().shopName(),
                    shop.lines().subtotal(),
                    shop.lines().shippingFee(),
                    shop.productDiscount(),
                    shop.shippingDiscount(),
                    shop.total(),
                    shop.lines().weightGrams(),
                    shop.lines().shipsOn(),
                    shop.lines().shipping().carrier(),
                    shop.lines().shippingOptions().stream()
                            .map(option -> new CarrierFee(
                                    option.carrier(), shop.lines().shippingFee(option)))
                            .toList(),
                    shop.lines().canSendApart() ? ParcelChoice.of(shop.lines()) : null);
        }
    }

    /** What the delivery costs when all is sent together, and when pre-orders are sent {@code apart}. */
    public record ParcelChoice(boolean apart, BigDecimal feeTogether, BigDecimal feeApart) {
        static ParcelChoice of(ShopLines lines) {
            return new ParcelChoice(
                    lines.apart(),
                    lines.sentApart(false).shippingFee(),
                    lines.sentApart(true).shippingFee());
        }
    }

    /** What the order of this shop would cost with each carrier. */
    public record CarrierFee(Carrier carrier, BigDecimal fee) {}

    /** {@code replacement}: chosen by the platform in place of a shop coupon that was removed. */
    public record AppliedCoupon(
            String code, CouponIssuer issuer, CouponType type, BigDecimal discount, boolean replacement) {
        static AppliedCoupon from(CouponSelection.Applied applied) {
            return new AppliedCoupon(
                    applied.coupon().code(),
                    applied.coupon().issuer(),
                    applied.coupon().type(),
                    applied.discount(),
                    applied.replacement());
        }
    }

    /** {@code discount} is what it takes off when it is the only coupon. */
    public record UsableCoupon(CouponController.CouponResponse coupon, BigDecimal discount) {
        static UsableCoupon from(CouponSelection.Applied usable) {
            return new UsableCoupon(CouponController.CouponResponse.from(usable.coupon()), usable.discount());
        }
    }

    private static DeliveryWish wish(String postalCode, Map<UUID, Carrier> carriers, Set<UUID> apart) {
        return new DeliveryWish(
                ShippingZone.of(postalCode), carriers == null ? Map.of() : carriers, apart == null ? Set.of() : apart);
    }

    private static List<String> orNone(List<String> couponCodes) {
        return couponCodes == null ? List.of() : couponCodes;
    }

    public record CheckoutResponse(
            UUID id,
            OrderStatus status,
            CancelReason cancelReason,
            BigDecimal merchandiseTotal,
            BigDecimal shippingTotal,
            BigDecimal productDiscount,
            BigDecimal shippingDiscount,
            BigDecimal pointsDiscount,
            BigDecimal grandTotal,
            String recipientName,
            String phone,
            String address,
            boolean cashOnDelivery,
            Instant paymentExpiresAt,
            Instant createdAt,
            List<OrderResponse> orders) {
        static CheckoutResponse from(Checkout checkout) {
            return new CheckoutResponse(
                    checkout.id(),
                    checkout.status(),
                    checkout.cancelReason(),
                    checkout.merchandiseTotal(),
                    checkout.shippingTotal(),
                    checkout.productDiscount(),
                    checkout.shippingDiscount(),
                    checkout.pointsDiscount(),
                    checkout.grandTotal(),
                    checkout.shippingAddress().recipientName(),
                    checkout.shippingAddress().phone(),
                    checkout.shippingAddress().address(),
                    checkout.cashOnDelivery(),
                    checkout.paymentExpiresAt(),
                    checkout.createdAt(),
                    checkout.orders().stream().map(OrderResponse::from).toList());
        }
    }
}
