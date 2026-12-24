package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Current catalog data of one variant, as returned by catalog-service. {@code imageUrl} is null without a picture,
 * {@code regularPrice} when {@code price} is not reduced, and {@code freeShippingFrom} when the shop never sends for
 * free. {@code saleLimit} is null unless {@code price} is that of a limited sale, and {@code shopOpensOn}
 * unless the shop is closed today. {@code preorderShipsOn} is null unless the shop starts to send the product on a later
 * day.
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
        int weightGrams,
        List<ShippingOption> shippingOptions,
        BigDecimal freeShippingFrom,
        String sellerKeycloakSub,
        boolean sellable,
        boolean mall,
        String imageUrl,
        SaleLimit saleLimit,
        LocalDate shopOpensOn,
        LocalDate preorderShipsOn
) {
}
