package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Which of the requested coupons a checkout can use: at most one per type, all from the same issuer.
 * Earlier codes win over later ones.
 */
public record CouponSelection(List<Applied> applied, List<Removed> removed) {

    /** {@code replacement} marks a platform coupon chosen in place of a shop coupon that was removed. */
    public record Applied(Coupon coupon, BigDecimal discount, boolean replacement) {
    }

    public record Removed(String code, CouponRejection reason) {
    }

    /**
     * @param known  the requested coupons that exist, by code
     * @param usable coupons that may replace a removed shop coupon
     */
    public static CouponSelection select(
            List<String> codes,
            Map<String, Coupon> known,
            List<Coupon> usable,
            List<ShopLines> shops,
            MemberTier customerTier,
            Instant now
    ) {
        List<Applied> applied = new ArrayList<>();
        List<Removed> removed = new ArrayList<>();
        List<CouponType> lostShopCoupons = new ArrayList<>();
        for (String code : codes) {
            Coupon coupon = known.get(code);
            Optional<CouponRejection> rejection = coupon == null
                    ? Optional.of(CouponRejection.NOT_FOUND)
                    : coupon.rejectionFor(shops, customerTier, now).or(() -> conflict(coupon, applied));
            if (rejection.isEmpty()) {
                applied.add(new Applied(coupon, coupon.discountFor(shops), false));
                continue;
            }
            removed.add(new Removed(code, rejection.get()));
            if (coupon != null && coupon.issuer() == CouponIssuer.SHOP) {
                lostShopCoupons.add(coupon.type());
            }
        }
        for (CouponType type : lostShopCoupons) {
            bestPlatformCoupon(type, usable, applied, shops, customerTier, now)
                    .ifPresent(best -> applied.add(new Applied(best, best.discountFor(shops), true)));
        }
        return new CouponSelection(List.copyOf(applied), List.copyOf(removed));
    }

    /** The biggest discount; of equal ones, the coupon that expires first. */
    private static Optional<Coupon> bestPlatformCoupon(
            CouponType type,
            List<Coupon> usable,
            List<Applied> applied,
            List<ShopLines> shops,
            MemberTier customerTier,
            Instant now
    ) {
        return usable.stream()
                .filter(coupon -> coupon.issuer() == CouponIssuer.PLATFORM && coupon.type() == type)
                .filter(coupon -> coupon.rejectionFor(shops, customerTier, now).isEmpty())
                .filter(coupon -> conflict(coupon, applied).isEmpty())
                .max(Comparator.comparing((Coupon coupon) -> coupon.discountFor(shops))
                        .thenComparing(Coupon::expiresAt, Comparator.reverseOrder())
                        .thenComparing(Coupon::code, Comparator.reverseOrder()));
    }

    private static Optional<CouponRejection> conflict(Coupon coupon, List<Applied> applied) {
        if (applied.stream().anyMatch(other -> other.coupon().type() == coupon.type())) {
            return Optional.of(CouponRejection.SAME_TYPE);
        }
        return applied.stream().anyMatch(other -> other.coupon().issuer() != coupon.issuer())
                ? Optional.of(CouponRejection.OTHER_ISSUER)
                : Optional.empty();
    }
}
