package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.CollectCouponsUseCase;
import com.apirat.shop.order.application.usecase.CollectCouponsUseCase.CollectedCoupon;
import com.apirat.shop.order.application.usecase.ManageCouponsUseCase;
import com.apirat.shop.order.application.usecase.ManageCouponsUseCase.MemberQuota;
import com.apirat.shop.order.application.usecase.ManageCouponsUseCase.Terms;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponIssuer;
import com.apirat.shop.order.domain.model.CouponRejection;
import com.apirat.shop.order.domain.model.CouponScope;
import com.apirat.shop.order.domain.model.CouponType;
import com.apirat.shop.order.domain.model.DiscountKind;
import com.apirat.shop.order.domain.model.MemberTier;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class CouponController {

    private final ManageCouponsUseCase coupons;
    private final CollectCouponsUseCase collected;

    public CouponController(ManageCouponsUseCase coupons, CollectCouponsUseCase collected) {
        this.coupons = coupons;
        this.collected = collected;
    }

    /** Member coupons used this month, or 204 without a membership. */
    @GetMapping("/api/v1/coupons/quota")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<MemberQuotaResponse> getMemberQuota(@AuthenticationPrincipal Jwt jwt) {
        return coupons.findMemberQuota(jwt.getSubject())
                .map(MemberQuotaResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    /** Public: what everybody can collect and use now, of a shop or, without one, of the platform. */
    @GetMapping("/api/v1/coupons/offers")
    public List<CouponResponse> listOffers(@RequestParam(required = false) UUID shopId) {
        return collected.listOffers(shopId).stream().map(CouponResponse::from).toList();
    }

    @GetMapping("/api/v1/coupons/collected")
    @PreAuthorize("hasRole('CUSTOMER')")
    public List<CollectedCouponResponse> listCollected(@AuthenticationPrincipal Jwt jwt) {
        return collected.list(jwt.getSubject()).stream()
                .map(CollectedCouponResponse::from)
                .toList();
    }

    @PutMapping("/api/v1/coupons/{id}/collected")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void collect(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        collected.collect(jwt.getSubject(), id);
    }

    @DeleteMapping("/api/v1/coupons/{id}/collected")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void discard(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        collected.discard(jwt.getSubject(), id);
    }

    @GetMapping("/api/v1/admin/coupons")
    @PreAuthorize("hasRole('ADMIN')")
    public List<ManagedCouponResponse> listPlatformCoupons() {
        return coupons.listPlatformCoupons().stream()
                .map(ManagedCouponResponse::from)
                .toList();
    }

    @PostMapping("/api/v1/admin/coupons")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('ADMIN')")
    public ManagedCouponResponse createPlatformCoupon(@Valid @RequestBody PlatformCouponRequest request) {
        return ManagedCouponResponse.from(
                coupons.createPlatformCoupon(request.terms().toTerms(), request.scope(), request.minTier()));
    }

    @PutMapping("/api/v1/admin/coupons/{id}/active")
    @PreAuthorize("hasRole('ADMIN')")
    public ManagedCouponResponse setPlatformCouponActive(
            @PathVariable UUID id, @Valid @RequestBody ActiveRequest request) {
        return ManagedCouponResponse.from(coupons.setPlatformCouponActive(id, request.active()));
    }

    @GetMapping("/api/v1/seller/coupons")
    @PreAuthorize("hasAuthority('SHOP_COUPONS')")
    public List<ManagedCouponResponse> listShopCoupons(@AuthenticationPrincipal Jwt jwt) {
        return coupons.listForSeller(jwt.getSubject()).stream()
                .map(ManagedCouponResponse::from)
                .toList();
    }

    @PostMapping("/api/v1/seller/coupons")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHOP_COUPONS')")
    public ManagedCouponResponse createShopCoupon(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody TermsRequest request) {
        return ManagedCouponResponse.from(coupons.createShopCoupon(jwt.getSubject(), request.toTerms()));
    }

    @PutMapping("/api/v1/seller/coupons/{id}/active")
    @PreAuthorize("hasAuthority('SHOP_COUPONS')")
    public ManagedCouponResponse setShopCouponActive(
            @AuthenticationPrincipal Jwt jwt, @PathVariable UUID id, @Valid @RequestBody ActiveRequest request) {
        return ManagedCouponResponse.from(coupons.setShopCouponActive(jwt.getSubject(), id, request.active()));
    }

    public record TermsRequest(
            @NotNull @Pattern(regexp = "[A-Za-z0-9]{4,20}", message = "must be 4 to 20 letters or digits")
            String code,

            @NotNull CouponType type,
            @NotNull DiscountKind discountKind,

            @NotNull @Positive @Digits(integer = 10, fraction = 2)
            BigDecimal discountValue,

            @NotNull @PositiveOrZero @Digits(integer = 10, fraction = 2)
            BigDecimal minSpend,

            @Positive @Digits(integer = 10, fraction = 2) BigDecimal maxDiscount,
            Instant startsAt,
            @NotNull @Future Instant expiresAt,
            @NotNull @Positive @Max(1_000_000) Integer usageLimit,
            @Positive @Max(1_000_000) Integer perCustomerLimit) {
        @AssertTrue(message = "percent must not be over 100")
        boolean isDiscountInRange() {
            return discountKind != DiscountKind.PERCENT
                    || discountValue == null
                    || discountValue.compareTo(BigDecimal.valueOf(100)) <= 0;
        }

        @AssertTrue(message = "must start before it expires")
        boolean isPeriodInOrder() {
            return startsAt == null || expiresAt == null || startsAt.isBefore(expiresAt);
        }

        Terms toTerms() {
            return new Terms(
                    code,
                    type,
                    discountKind,
                    discountValue,
                    minSpend,
                    maxDiscount,
                    startsAt,
                    expiresAt,
                    usageLimit,
                    perCustomerLimit);
        }
    }

    /** {@code minTier} is optional. */
    public record PlatformCouponRequest(
            @NotNull CouponScope scope,
            MemberTier minTier,
            @NotNull @Valid TermsRequest terms) {
        @AssertTrue(message = "scope must be ALL or MALL")
        boolean isPlatformScope() {
            return scope != CouponScope.SHOP;
        }
    }

    public record ActiveRequest(@NotNull Boolean active) {}

    public record MemberQuotaResponse(MemberTier tier, int monthlyQuota, int used, Instant periodEnd) {
        static MemberQuotaResponse from(MemberQuota quota) {
            return new MemberQuotaResponse(
                    quota.membership().tier(),
                    quota.membership().monthlyQuota(),
                    quota.used(),
                    quota.membership().periodEnd());
        }
    }

    public record CouponResponse(
            UUID id,
            String code,
            CouponIssuer issuer,
            CouponScope scope,
            UUID shopId,
            CouponType type,
            DiscountKind discountKind,
            BigDecimal discountValue,
            BigDecimal minSpend,
            BigDecimal maxDiscount,
            MemberTier minTier,
            Instant startsAt,
            Instant expiresAt,
            Integer perCustomerLimit) {
        static CouponResponse from(Coupon coupon) {
            return new CouponResponse(
                    coupon.id(),
                    coupon.code(),
                    coupon.issuer(),
                    coupon.scope(),
                    coupon.shopId(),
                    coupon.type(),
                    coupon.discountKind(),
                    coupon.discountValue(),
                    coupon.minSpend(),
                    coupon.maxDiscount(),
                    coupon.minTier(),
                    coupon.startsAt(),
                    coupon.expiresAt(),
                    coupon.perCustomerLimit());
        }
    }

    /** {@code rejection} says why the coupon cannot be used now, whatever is in the cart; null when it can. */
    public record CollectedCouponResponse(CouponResponse coupon, CouponRejection rejection) {

        static CollectedCouponResponse from(CollectedCoupon collected) {
            return new CollectedCouponResponse(CouponResponse.from(collected.coupon()), collected.rejection());
        }
    }

    /** With the figures only the issuer sees. */
    public record ManagedCouponResponse(CouponResponse coupon, int usageLimit, int usedCount, boolean active) {
        static ManagedCouponResponse from(Coupon coupon) {
            return new ManagedCouponResponse(
                    CouponResponse.from(coupon), coupon.usageLimit(), coupon.usedCount(), coupon.active());
        }
    }
}
