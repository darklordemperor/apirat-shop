package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Current catalog data of one variant, as returned by catalog-service. {@code imageUrl} is null without a picture,
 * {@code regularPrice} when {@code price} is not reduced, and {@code freeShippingFrom} when the shop never sends for
 * free.
 */
public record VariantSnapshot(
        UUID variantId,
        UUID productId,
        String productSlug,
        String productName,
        String optionLabel,
        String sku,
        BigDecimal price,
        BigDecimal regularPrice,
        UUID shopId,
        String shopName,
        BigDecimal shippingFee,
        BigDecimal freeShippingFrom,
        String sellerKeycloakSub,
        boolean sellable,
        boolean mall,
        String imageUrl
) {
}
