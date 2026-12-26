package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

/**
 * What was bought, frozen at checkout. {@code imageUrl} is null without a picture. {@code discount} is what the bundle
 * {@code bundleId} took off all units together; without one it is zero and the id null.
 */
public record OrderItem(
        UUID variantId,
        UUID productId,
        String productSlug,
        String productName,
        String optionLabel,
        String sku,
        BigDecimal unitPrice,
        int quantity,
        String imageUrl,
        BigDecimal discount,
        UUID bundleId) {

    static OrderItem snapshot(PricedLine line) {
        VariantSnapshot variant = line.variant();
        return new OrderItem(
                variant.variantId(),
                variant.productId(),
                variant.productSlug(),
                variant.productName(),
                variant.optionLabel(),
                variant.sku(),
                variant.price(),
                line.quantity(),
                variant.imageUrl(),
                line.discount(),
                line.share() == null ? null : line.share().bundleId());
    }

    /** What some of the units cost, before coupons: each has the same part of the discount. */
    BigDecimal priceOf(int units) {
        return unitPrice
                .multiply(BigDecimal.valueOf(quantity))
                .subtract(discount)
                .multiply(BigDecimal.valueOf(units))
                .divide(BigDecimal.valueOf(quantity), 2, RoundingMode.HALF_UP);
    }
}
