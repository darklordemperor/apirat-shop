package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.MembershipClient;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponIssuer;
import com.apirat.shop.order.domain.model.CouponScope;
import com.apirat.shop.order.domain.model.CouponType;
import com.apirat.shop.order.domain.model.DiscountKind;
import com.apirat.shop.order.domain.model.MemberTier;
import com.apirat.shop.order.domain.model.Membership;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * The terms of a coupon never change after it was created; it can only be stopped and resumed. So what a
 * customer saw in the preview is what the checkout applies.
 */
public class ManageCouponsUseCase {

    private final CouponRepository coupons;
    private final CatalogClient catalog;
    private final MembershipClient memberships;
    private final Clock clock;

    public ManageCouponsUseCase(
            CouponRepository coupons,
            CatalogClient catalog,
            MembershipClient memberships,
            Clock clock
    ) {
        this.coupons = coupons;
        this.catalog = catalog;
        this.memberships = memberships;
        this.clock = clock;
    }

    /** {@code maxDiscount}, {@code startsAt} and {@code perCustomerLimit} are optional. */
    public record Terms(
            String code,
            CouponType type,
            DiscountKind discountKind,
            BigDecimal discountValue,
            BigDecimal minSpend,
            BigDecimal maxDiscount,
            Instant startsAt,
            Instant expiresAt,
            int usageLimit,
            Integer perCustomerLimit
    ) {
    }

    /** Member coupons used this month. */
    public record MemberQuota(Membership membership, int used) {
    }

    /** Codes are not case sensitive. */
    static String normalizeCode(String code) {
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /** Without the coupons that this customer already used as often as allowed. */
    public List<Coupon> listUsable(String customerKeycloakSub, Collection<UUID> shopIds) {
        Set<UUID> usedUp = coupons.findUsedUpBy(customerKeycloakSub);
        return coupons.findUsable(shopIds, Instant.now(clock)).stream()
                .filter(coupon -> !usedUp.contains(coupon.id()))
                .toList();
    }

    /** Empty without a membership. */
    public Optional<MemberQuota> findMemberQuota(String customerKeycloakSub) {
        return memberships.findOwnMembership().map(membership -> new MemberQuota(
                membership, coupons.countMemberCoupons(customerKeycloakSub, membership.periodStart())));
    }

    public List<Coupon> listPlatformCoupons() {
        return coupons.findPlatformCoupons();
    }

    public List<Coupon> listForSeller(String sellerKeycloakSub) {
        return coupons.findBySeller(sellerKeycloakSub);
    }

    public Coupon createPlatformCoupon(Terms terms, CouponScope scope, MemberTier minTier) {
        return create(terms, CouponIssuer.PLATFORM, scope, null, null, minTier);
    }

    public Coupon createShopCoupon(String sellerKeycloakSub, Terms terms) {
        UUID shopId = catalog.findOwnShopId()
                .orElseThrow(() -> new ResourceNotFoundException("You do not have a shop yet"));
        return create(terms, CouponIssuer.SHOP, CouponScope.SHOP, shopId, sellerKeycloakSub, null);
    }

    public Coupon setPlatformCouponActive(UUID id, boolean active) {
        return setActive(id, active, coupon -> coupon.issuer() == CouponIssuer.PLATFORM);
    }

    public Coupon setShopCouponActive(String sellerKeycloakSub, UUID id, boolean active) {
        return setActive(id, active, coupon -> sellerKeycloakSub.equals(coupon.sellerKeycloakSub()));
    }

    private Coupon create(
            Terms terms,
            CouponIssuer issuer,
            CouponScope scope,
            UUID shopId,
            String sellerKeycloakSub,
            MemberTier minTier
    ) {
        Coupon coupon = new Coupon(UUID.randomUUID(), normalizeCode(terms.code()), issuer, scope, shopId,
                sellerKeycloakSub, terms.type(), terms.discountKind(), terms.discountValue(), terms.minSpend(),
                terms.maxDiscount(), minTier, terms.startsAt(), terms.expiresAt(), terms.usageLimit(),
                terms.perCustomerLimit(), 0, true, Instant.now(clock));
        if (!coupons.insert(coupon)) {
            throw new BusinessConflictException("coupon-code-taken", "Coupon code is already taken");
        }
        return coupon;
    }

    private Coupon setActive(UUID id, boolean active, Predicate<Coupon> owned) {
        coupons.findById(id).filter(owned).orElseThrow(() -> new ResourceNotFoundException("Coupon not found"));
        coupons.setActive(id, active, Instant.now(clock));
        return coupons.findById(id).orElseThrow();
    }
}
