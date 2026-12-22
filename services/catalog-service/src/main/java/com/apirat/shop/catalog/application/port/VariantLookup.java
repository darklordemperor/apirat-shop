package com.apirat.shop.catalog.application.port;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Read model for order-service: everything a cart line or an order snapshot needs, by variant id.
 */
public interface VariantLookup {

    /** Unknown ids are left out. Retired, blocked and deleted variants are returned as not sellable. */
    List<VariantSnapshot> findByIds(Collection<UUID> variantIds);

    /** {@code optionLabel} reads like "Color: Black, Size: M" and is empty for the default variant. {@code imageUrl} can be null. */
    record VariantSnapshot(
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
}
