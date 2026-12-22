package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What was bought, frozen at checkout. {@code imageUrl} is null without a picture.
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
        String imageUrl
) {

    static OrderItem snapshot(PricedLine line) {
        VariantSnapshot variant = line.variant();
        return new OrderItem(variant.variantId(), variant.productId(), variant.productSlug(), variant.productName(),
                variant.optionLabel(), variant.sku(), variant.price(), line.quantity(), variant.imageUrl());
    }
}
