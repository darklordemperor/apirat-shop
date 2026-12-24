package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

/**
 * Server-side price of the selected lines with the given coupons, split per shop.
 */
public record Quote(List<ShopQuote> shops, List<CouponSelection.Applied> coupons) {

    public record ShopQuote(ShopLines lines, BigDecimal productDiscount, BigDecimal shippingDiscount) {

        public BigDecimal total() {
            return lines.subtotal().add(lines.shippingFee()).subtract(productDiscount).subtract(shippingDiscount);
        }
    }

    public static Quote of(List<ShopLines> shops, List<CouponSelection.Applied> coupons) {
        Map<UUID, BigDecimal> product = shares(CouponType.PRODUCT, shops, coupons);
        Map<UUID, BigDecimal> shipping = shares(CouponType.SHIPPING, shops, coupons);
        return new Quote(shops.stream()
                .map(shop -> new ShopQuote(
                        shop,
                        product.getOrDefault(shop.shopId(), BigDecimal.ZERO),
                        shipping.getOrDefault(shop.shopId(), BigDecimal.ZERO)))
                .toList(), coupons);
    }

    /** What each bundle took off, in the order of the lines. It is no longer part of the totals. */
    public List<PricedLine.BundleShare> bundles() {
        Map<UUID, PricedLine.BundleShare> byId = new LinkedHashMap<>();
        shops.stream()
                .flatMap(shop -> shop.lines().lines().stream())
                .map(PricedLine::share)
                .filter(Objects::nonNull)
                .forEach(share -> byId.merge(share.bundleId(), share, (a, b) -> new PricedLine.BundleShare(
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

    public BigDecimal grandTotal() {
        return sum(ShopQuote::total);
    }

    private BigDecimal sum(Function<ShopQuote, BigDecimal> amount) {
        return shops.stream().map(amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static Map<UUID, BigDecimal> shares(
            CouponType type,
            List<ShopLines> shops,
            List<CouponSelection.Applied> coupons
    ) {
        return coupons.stream()
                .filter(applied -> applied.coupon().type() == type)
                .findFirst()
                .map(applied -> applied.coupon().allocate(shops))
                .orElse(Map.of());
    }
}
