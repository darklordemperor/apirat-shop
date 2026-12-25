package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Server-side price of the selected lines with the given coupons and points, split per shop.
 */
public record Quote(List<ShopQuote> shops, List<CouponSelection.Applied> coupons) {

    private static final BigDecimal BAHT_PER_POINT_EARNED = new BigDecimal("100");
    /** Points pay at most one part in this many of the products. */
    private static final BigDecimal POINTS_SHARE = new BigDecimal("2");

    /** {@code pointsDiscount} is always a whole number: one point is one baht. */
    public record ShopQuote(
            ShopLines lines, BigDecimal productDiscount, BigDecimal shippingDiscount, BigDecimal pointsDiscount) {

        public BigDecimal total() {
            return lines.subtotal()
                    .add(lines.shippingFee())
                    .subtract(productDiscount)
                    .subtract(shippingDiscount)
                    .subtract(pointsDiscount);
        }

        /**
         * One for each parcel. Discounts are split by what each part costs; the shares add up exactly, and none is
         * more than the amount it reduces.
         */
        public List<ShopQuote> parcels() {
            List<ShopLines> parts = lines.parcels();
            if (parts.size() == 1) {
                return List.of(this);
            }
            ShopLines now = parts.getFirst();
            ShopLines later = parts.getLast();
            BigDecimal product = share(productDiscount, now.subtotal(), lines.subtotal(), 2);
            BigDecimal shipping = share(shippingDiscount, now.shippingFee(), lines.shippingFee(), 2);
            BigDecimal laterPaid = later.subtotal().subtract(productDiscount.subtract(product));
            // Points are whole, so rounding could give the later part more than it costs
            BigDecimal laterPoints = pointsDiscount
                    .subtract(share(pointsDiscount, now.subtotal().subtract(product), productsWithCoupon(), 0))
                    .min(laterPaid.setScale(0, RoundingMode.DOWN));
            return List.of(
                    new ShopQuote(now, product, shipping, pointsDiscount.subtract(laterPoints)),
                    new ShopQuote(
                            later,
                            productDiscount.subtract(product),
                            shippingDiscount.subtract(shipping),
                            laterPoints));
        }

        /** The most points it can take: they are whole in each of its orders. */
        private BigDecimal wholeBaht() {
            return parcels().stream()
                    .map(parcel -> parcel.productsWithCoupon().setScale(0, RoundingMode.DOWN))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        private static BigDecimal share(BigDecimal discount, BigDecimal part, BigDecimal whole, int scale) {
            return whole.signum() == 0
                    ? BigDecimal.ZERO
                    : discount.multiply(part).divide(whole, scale, RoundingMode.DOWN);
        }

        private BigDecimal productsWithCoupon() {
            return lines.subtotal().subtract(productDiscount);
        }
    }

    public static Quote of(List<ShopLines> shops, List<CouponSelection.Applied> coupons) {
        Map<UUID, BigDecimal> product = shares(CouponType.PRODUCT, shops, coupons);
        Map<UUID, BigDecimal> shipping = shares(CouponType.SHIPPING, shops, coupons);
        return new Quote(
                shops.stream()
                        .map(shop -> new ShopQuote(
                                shop,
                                product.getOrDefault(shop.shopId(), BigDecimal.ZERO),
                                shipping.getOrDefault(shop.shopId(), BigDecimal.ZERO),
                                BigDecimal.ZERO))
                        .toList(),
                coupons);
    }

    /** Uses as many of these points as possible. Each shop gets a share by the price of its products. */
    public Quote withPoints(int available) {
        BigDecimal base = sum(ShopQuote::productsWithCoupon);
        int used = base.divide(POINTS_SHARE, 0, RoundingMode.DOWN)
                .min(BigDecimal.valueOf(available))
                .intValueExact();
        if (used <= 0) {
            return this;
        }
        List<ShopQuote> changed = new ArrayList<>();
        BigDecimal runningBase = BigDecimal.ZERO;
        BigDecimal allocated = BigDecimal.ZERO;
        for (ShopQuote shop : shops) {
            runningBase = runningBase.add(shop.productsWithCoupon());
            // Rounding may give a shop more than its share, but never more than its products cost
            BigDecimal share = BigDecimal.valueOf(used)
                    .multiply(runningBase)
                    .divide(base, 0, RoundingMode.DOWN)
                    .subtract(allocated)
                    .min(shop.wholeBaht());
            changed.add(new ShopQuote(shop.lines(), shop.productDiscount(), shop.shippingDiscount(), share));
            allocated = allocated.add(share);
        }
        return new Quote(changed, coupons);
    }

    /** What the customer earns with the orders when nothing is returned. */
    public int pointsEarned() {
        return shops.stream()
                .flatMap(shop -> shop.parcels().stream())
                .mapToInt(shop -> pointsFor(shop.productsWithCoupon().subtract(shop.pointsDiscount())))
                .sum();
    }

    /** {@code paid} is only for products: points and the delivery earn none. */
    static int pointsFor(BigDecimal paid) {
        return paid.max(BigDecimal.ZERO)
                .divide(BAHT_PER_POINT_EARNED, 0, RoundingMode.DOWN)
                .intValueExact();
    }

    /** What each bundle took off, in the order of the lines. It is no longer part of the totals. */
    public List<PricedLine.BundleShare> bundles() {
        Map<UUID, PricedLine.BundleShare> byId = new LinkedHashMap<>();
        shops.stream()
                .flatMap(shop -> shop.lines().lines().stream())
                .map(PricedLine::share)
                .filter(Objects::nonNull)
                .forEach(share -> byId.merge(
                        share.bundleId(),
                        share,
                        (a, b) -> new PricedLine.BundleShare(
                                a.bundleId(), a.name(), a.discount().add(b.discount()))));
        return List.copyOf(byId.values());
    }

    public BigDecimal merchandiseTotal() {
        return sum(shop -> shop.lines().subtotal());
    }

    public BigDecimal shippingTotal() {
        return sum(shop -> shop.lines().shippingFee());
    }

    public BigDecimal productDiscount() {
        return sum(ShopQuote::productDiscount);
    }

    public BigDecimal shippingDiscount() {
        return sum(ShopQuote::shippingDiscount);
    }

    public BigDecimal pointsDiscount() {
        return sum(ShopQuote::pointsDiscount);
    }

    public BigDecimal grandTotal() {
        return sum(ShopQuote::total);
    }

    private BigDecimal sum(Function<ShopQuote, BigDecimal> amount) {
        return shops.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Map<UUID, BigDecimal> shares(
            CouponType type, List<ShopLines> shops, List<CouponSelection.Applied> coupons) {
        return coupons.stream()
                .filter(applied -> applied.coupon().type() == type)
                .findFirst()
                .map(applied -> applied.coupon().allocate(shops))
                .orElse(Map.of());
    }
}
