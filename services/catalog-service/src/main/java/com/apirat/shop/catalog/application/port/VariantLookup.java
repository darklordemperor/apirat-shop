package com.apirat.shop.catalog.application.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Read model for order-service: everything a cart line or an order snapshot needs, by variant id.
 */
public interface VariantLookup {

    /** Unknown ids are left out. Retired, hidden, blocked and deleted variants are returned as not sellable. */
    List<VariantSnapshot> findByIds(Collection<UUID> variantIds);

    /**
     * {@code optionLabel} reads like "Color: Black, Size: M" and is empty for the default variant. {@code price} is what
     * a customer pays now; {@code regularPrice} is the one without the sale, and null when there is no sale.
     * {@code freeShippingFrom} and {@code imageUrl} can be null.
     */
    record VariantSnapshot(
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
}
