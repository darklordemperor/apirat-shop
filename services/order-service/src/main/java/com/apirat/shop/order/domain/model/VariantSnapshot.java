package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Current catalog data of one variant, as returned by catalog-service. {@code imageUrl} is null without a picture.
 */
public record VariantSnapshot(
        UUID variantId,
        UUID productId,
        String productSlug,
        String productName,
        String optionLabel,
        String sku,
        BigDecimal price,
        UUID shopId,
        String shopName,
        BigDecimal shippingFee,
        String sellerKeycloakSub,
        boolean sellable,
        boolean mall,
        String imageUrl
) {
}
