package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * {@code shopId} and {@code sellerKeycloakSub} are set only for shop coupons; {@code maxDiscount},
 * {@code minTier}, {@code startsAt} and {@code perCustomerLimit} are optional.
 */
public record Coupon(
        UUID id,
        String code,
        CouponIssuer issuer,
        CouponScope scope,
        UUID shopId,
        String sellerKeycloakSub,
        CouponType type,
        DiscountKind discountKind,
        BigDecimal discountValue,
        BigDecimal minSpend,
        BigDecimal maxDiscount,
        MemberTier minTier,
        Instant startsAt,
        Instant expiresAt,
        int usageLimit,
        Integer perCustomerLimit,
        int usedCount,
        boolean active,
        Instant createdAt) {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int MONEY_SCALE = 2;

    /** Such a coupon also counts against the monthly quota of the membership. */
    public boolean membersOnly() {
        return minTier != null;
    }

    /** Empty when the coupon can be used. {@code customerTier} is null for customers without a membership. */
    public Optional<CouponRejection> rejectionFor(List<ShopLines> shops, MemberTier customerTier, Instant now) {
        return Optional.ofNullable(findRejection(shops, customerTier, now));
    }

    /** Why nobody can use the coupon now, whatever they buy. */
    public Optional<CouponRejection> unavailability(Instant now) {
        return Optional.ofNullable(findUnavailability(now));
    }

    private CouponRejection findUnavailability(Instant now) {
        if (!active) {
            return CouponRejection.INACTIVE;
        }
        if (startsAt != null && now.isBefore(startsAt)) {
            return CouponRejection.NOT_STARTED;
        }
        if (!now.isBefore(expiresAt)) {
            return CouponRejection.EXPIRED;
        }
        if (usedCount >= usageLimit) {
            return CouponRejection.USED_UP;
        }
        return null;
    }

    private CouponRejection findRejection(List<ShopLines> shops, MemberTier customerTier, Instant now) {
        CouponRejection unavailable = findUnavailability(now);
        if (unavailable != null) {
            return unavailable;
        }
        if (scope == CouponScope.SHOP
                && (shops.size() != 1 || !shops.getFirst().shopId().equals(shopId))) {
            return CouponRejection.OTHER_SHOP;
        }
        if (shops.stream().noneMatch(this::covers)) {
            return CouponRejection.MALL_ONLY;
        }
        if (minTier != null && (customerTier == null || customerTier.compareTo(minTier) < 0)) {
            return CouponRejection.TIER_REQUIRED;
        }
        if (sum(shops, CouponType.PRODUCT).compareTo(minSpend) < 0) {
            return CouponRejection.MIN_SPEND;
        }
        return discountFor(shops).signum() == 0 ? CouponRejection.NOTHING_TO_DISCOUNT : null;
    }

    /** Never more than the amount it reduces. */
    public BigDecimal discountFor(List<ShopLines> shops) {
        BigDecimal base = sum(shops, type);
        BigDecimal discount = discountKind == DiscountKind.FIXED
                ? discountValue
                : base.multiply(discountValue).divide(HUNDRED, MONEY_SCALE, RoundingMode.HALF_UP);
        if (maxDiscount != null) {
            discount = discount.min(maxDiscount);
        }
        return discount.min(base);
    }

    /**
     * Splits the discount over the covered shops in proportion to what each one contributes, by shop id.
     * Each share is the growth of the rounded-down running total, so the shares add up exactly, the last
     * one takes the remainder, and none exceeds the amount it reduces.
     */
    public Map<UUID, BigDecimal> allocate(List<ShopLines> shops) {
        BigDecimal base = sum(shops, type);
        BigDecimal discount = discountFor(shops);
        Map<UUID, BigDecimal> shares = new LinkedHashMap<>();
        BigDecimal runningBase = BigDecimal.ZERO;
        BigDecimal allocated = BigDecimal.ZERO;
        for (ShopLines shop : shops) {
            if (covers(shop) && base.signum() > 0) {
                runningBase = runningBase.add(reducible(shop, type));
                BigDecimal runningDiscount =
                        discount.multiply(runningBase).divide(base, MONEY_SCALE, RoundingMode.DOWN);
                shares.put(shop.shopId(), runningDiscount.subtract(allocated));
                allocated = runningDiscount;
            }
        }
        return shares;
    }

    private boolean covers(ShopLines shop) {
        return switch (scope) {
            case ALL -> true;
            case SHOP -> shop.shopId().equals(shopId);
            case MALL -> shop.mall();
        };
    }

    private BigDecimal sum(List<ShopLines> shops, CouponType reduced) {
        return shops.stream()
                .filter(this::covers)
                .map(shop -> reducible(shop, reduced))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static BigDecimal reducible(ShopLines shop, CouponType reduced) {
        return reduced == CouponType.PRODUCT ? shop.subtotal() : shop.shippingFee();
    }
}
