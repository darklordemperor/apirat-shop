package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Which of the requested coupons a checkout can use: at most one per type, all from the same issuer.
 * Earlier codes win over later ones.
 */
public record CouponSelection(List<Applied> applied, List<Removed> removed) {

    /** {@code replacement} marks a platform coupon chosen in place of a shop coupon that was removed. */
    public record Applied(Coupon coupon, BigDecimal discount, boolean replacement) {}

    public record Removed(String code, CouponRejection reason) {}

    /**
     * @param known  the requested coupons that exist, by code
     * @param usable coupons that may replace a removed shop coupon
     * @param usedUp coupons that this customer may not use once more
     */
    public static CouponSelection select(
            List<String> codes,
            Map<String, Coupon> known,
            List<Coupon> usable,
            List<ShopLines> shops,
            MemberBenefits benefits,
            Set<UUID> usedUp,
            Instant now) {
        List<Applied> applied = new ArrayList<>();
        List<Removed> removed = new ArrayList<>();
        List<CouponType> lostShopCoupons = new ArrayList<>();
        for (String code : codes) {
            Coupon coupon = known.get(code);
            Optional<CouponRejection> rejection = coupon == null
                    ? Optional.of(CouponRejection.NOT_FOUND)
                    : coupon.rejectionFor(shops, benefits.tier(), now)
                            .or(() -> usedUp.contains(coupon.id())
                                    ? Optional.of(CouponRejection.CUSTOMER_LIMIT)
                                    : Optional.empty())
                            .or(() -> conflict(coupon, applied, benefits));
            if (rejection.isEmpty()) {
                applied.add(new Applied(coupon, coupon.discountFor(shops), false));
                continue;
            }
            removed.add(new Removed(code, rejection.get()));
            if (coupon != null && coupon.issuer() == CouponIssuer.SHOP) {
                lostShopCoupons.add(coupon.type());
            }
        }
        List<Coupon> replacements =
                usable.stream().filter(coupon -> !usedUp.contains(coupon.id())).toList();
        for (CouponType type : lostShopCoupons) {
            bestPlatformCoupon(type, replacements, applied, shops, benefits, now)
                    .ifPresent(best -> applied.add(new Applied(best, best.discountFor(shops), true)));
        }
        return new CouponSelection(List.copyOf(applied), List.copyOf(removed));
    }

    /**
     * Those of the {@code candidates} that this customer can use for these goods, each on its own; the biggest discount
     * first. By the same rules as {@link #select}, so what a customer can pick is what a checkout accepts.
     */
    public static List<Applied> usable(
            List<Coupon> candidates, List<ShopLines> shops, MemberBenefits benefits, Set<UUID> usedUp, Instant now) {
        return candidates.stream()
                .flatMap(coupon -> select(
                        List.of(coupon.code()), Map.of(coupon.code(), coupon), List.of(), shops, benefits, usedUp, now)
                        .applied()
                        .stream())
                .sorted(Comparator.comparing(Applied::discount)
                        .reversed()
                        .thenComparing(use -> use.coupon().expiresAt())
                        .thenComparing(use -> use.coupon().code()))
                .toList();
    }

    /** The biggest discount; of equal ones, the coupon that expires first. */
    private static Optional<Coupon> bestPlatformCoupon(
            CouponType type,
            List<Coupon> usable,
            List<Applied> applied,
            List<ShopLines> shops,
            MemberBenefits benefits,
            Instant now) {
        return usable.stream()
                .filter(coupon -> coupon.issuer() == CouponIssuer.PLATFORM && coupon.type() == type)
                .filter(coupon ->
                        coupon.rejectionFor(shops, benefits.tier(), now).isEmpty())
                .filter(coupon -> conflict(coupon, applied, benefits).isEmpty())
                .max(Comparator.comparing((Coupon coupon) -> coupon.discountFor(shops))
                        .thenComparing(Coupon::expiresAt, Comparator.reverseOrder())
                        .thenComparing(Coupon::code, Comparator.reverseOrder()));
    }

    /** How many of the applied coupons count against the monthly quota. */
    public int memberCoupons() {
        return countMemberCoupons(applied);
    }

    private static int countMemberCoupons(List<Applied> applied) {
        return (int) applied.stream().filter(use -> use.coupon().membersOnly()).count();
    }

    private static Optional<CouponRejection> conflict(Coupon coupon, List<Applied> applied, MemberBenefits benefits) {
        if (applied.stream().anyMatch(other -> other.coupon().type() == coupon.type())) {
            return Optional.of(CouponRejection.SAME_TYPE);
        }
        if (applied.stream().anyMatch(other -> other.coupon().issuer() != coupon.issuer())) {
            return Optional.of(CouponRejection.OTHER_ISSUER);
        }
        return coupon.membersOnly() && countMemberCoupons(applied) >= benefits.memberCouponsLeft()
                ? Optional.of(CouponRejection.QUOTA_USED_UP)
                : Optional.empty();
    }
}
