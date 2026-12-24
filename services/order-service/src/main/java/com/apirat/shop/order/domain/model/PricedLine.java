package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/** {@code share} is null unless a {@link Bundle} lowers the price of this line. */
public record PricedLine(VariantSnapshot variant, int quantity, BundleShare share) {

    /** What one bundle takes off the whole line. */
    public record BundleShare(UUID bundleId, String name, BigDecimal discount) {
    }

    public PricedLine(VariantSnapshot variant, int quantity) {
        this(variant, quantity, null);
    }

    public BigDecimal discount() {
        return share == null ? BigDecimal.ZERO : share.discount();
    }

    /** What the customer pays for the line before coupons. */
    public BigDecimal total() {
        return variant.price().multiply(BigDecimal.valueOf(quantity)).subtract(discount());
    }
}
