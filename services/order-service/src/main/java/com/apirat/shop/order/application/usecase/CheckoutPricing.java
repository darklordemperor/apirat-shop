package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.BundleRepository;
import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.MembershipClient;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.model.Bundle;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponIssuer;
import com.apirat.shop.order.domain.model.CouponSelection;
import com.apirat.shop.order.domain.model.MemberBenefits;
import com.apirat.shop.order.domain.model.Membership;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.ShopLines;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * What the selected goods cost: today's prices of the catalogue, bundles, and coupons with the benefits of members.
 */
public class CheckoutPricing {

    private final CartRepository carts;
    private final CatalogClient catalog;
    private final CouponRepository coupons;
    private final BundleRepository bundles;
    private final MembershipClient memberships;

    public CheckoutPricing(
            CartRepository carts,
            CatalogClient catalog,
            CouponRepository coupons,
            BundleRepository bundles,
            MembershipClient memberships) {
        this.carts = carts;
        this.catalog = catalog;
        this.coupons = coupons;
        this.bundles = bundles;
        this.memberships = memberships;
    }

    List<PricedLine> priceSelectedLines(String customerKeycloakSub, Set<UUID> variantIds) {
        List<CartLine> selected = carts.findLines(customerKeycloakSub).stream()
                .filter(line -> variantIds.contains(line.variantId()))
                .toList();
        if (selected.size() != variantIds.size()) {
            throw new BusinessConflictException("cart-changed", "Some items are no longer in the cart");
        }
        Map<UUID, VariantSnapshot> variants = catalog.findVariants(variantIds).stream()
                .filter(VariantSnapshot::sellable)
                .collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
        if (variants.size() != selected.size()) {
            throw new BusinessConflictException("items-unavailable", "Some items are no longer available");
        }
        if (variants.values().stream().anyMatch(variant -> variant.shopOpensOn() != null)) {
            throw new BusinessConflictException(
                    "shop-on-holiday", "A shop is closed for some days; please review the cart");
        }
        return selected.stream()
                .map(line -> new PricedLine(variants.get(line.variantId()), line.quantity()))
                .toList();
    }

    List<Bundle> findBundles(List<PricedLine> lines, Instant now) {
        return bundles.findRunning(
                lines.stream().map(line -> line.variant().shopId()).distinct().toList(), now);
    }

    /** {@code membership} is null when the customer has none or when no coupon asked for one. */
    record Choice(CouponSelection selection, Membership membership) {}

    Choice choose(
            String customerKeycloakSub,
            List<String> couponCodes,
            List<Coupon> replacements,
            List<ShopLines> shops,
            Instant now) {
        List<String> codes = normalized(couponCodes);
        Map<String, Coupon> known =
                coupons.findByCodes(codes).stream().collect(Collectors.toMap(Coupon::code, Function.identity()));
        Membership membership = needsMembership(known.values(), replacements)
                ? memberships.findOwnMembership().orElse(null)
                : null;
        return new Choice(
                CouponSelection.select(
                        codes,
                        known,
                        replacements,
                        shops,
                        benefits(customerKeycloakSub, membership),
                        coupons.findUsedUpBy(customerKeycloakSub),
                        now),
                membership);
    }

    /** The coupons of the platform and of these shops that the customer can use for these goods. */
    List<CouponSelection.Applied> findUsable(String customerKeycloakSub, List<ShopLines> shops, Instant now) {
        List<Coupon> running =
                coupons.findUsable(shops.stream().map(ShopLines::shopId).toList(), now);
        Membership membership = running.stream().anyMatch(Coupon::membersOnly)
                ? memberships.findOwnMembership().orElse(null)
                : null;
        return CouponSelection.usable(
                running,
                shops,
                benefits(customerKeycloakSub, membership),
                coupons.findUsedUpBy(customerKeycloakSub),
                now);
    }

    private MemberBenefits benefits(String customerKeycloakSub, Membership membership) {
        return membership == null
                ? MemberBenefits.NONE
                : MemberBenefits.of(
                        membership, coupons.countMemberCoupons(customerKeycloakSub, membership.periodStart()));
    }

    /** Asks user-service only when the answer matters, so other checkouts work without it. */
    private static boolean needsMembership(Collection<Coupon> requested, List<Coupon> replacements) {
        return requested.stream().anyMatch(Coupon::membersOnly)
                || requested.stream().anyMatch(coupon -> coupon.issuer() == CouponIssuer.SHOP)
                        && replacements.stream().anyMatch(Coupon::membersOnly);
    }

    /** Quota first, then always by coupon id, so two checkouts taking the same coupons cannot deadlock. */
    void redeem(Checkout checkout, Choice choice) {
        int memberCoupons = choice.selection().memberCoupons();
        if (memberCoupons > 0
                && !coupons.takeMemberQuota(checkout.customerKeycloakSub(), choice.membership(), memberCoupons)) {
            throw new BusinessConflictException(
                    "member-coupons-used-up", "The member coupons of this month are used up; please review the cart");
        }
        choice.selection().applied().stream()
                .sorted(Comparator.comparing(use -> use.coupon().id().toString()))
                .forEach(use -> {
                    Instant quotaPeriod =
                            use.coupon().membersOnly() ? choice.membership().periodStart() : null;
                    if (!coupons.redeem(checkout.id(), use, quotaPeriod, checkout.createdAt())) {
                        throw couponUnavailable(use.coupon().code());
                    }
                });
    }

    static BusinessConflictException couponUnavailable(String code) {
        return new BusinessConflictException(
                "coupon-unavailable", "Coupon %s can no longer be used; please review the cart".formatted(code));
    }

    static List<String> normalized(List<String> couponCodes) {
        return couponCodes.stream()
                .map(ManageCouponsUseCase::normalizeCode)
                .distinct()
                .toList();
    }
}
