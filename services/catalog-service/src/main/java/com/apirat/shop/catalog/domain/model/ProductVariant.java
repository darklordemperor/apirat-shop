package com.apirat.shop.catalog.domain.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A sellable combination with its own price. {@code optionValues} holds one value per option group,
 * in group order, and is empty for the default variant of a product without options.
 */
public record ProductVariant(UUID id, String sku, BigDecimal price, List<String> optionValues) {

    public ProductVariant {
        optionValues = List.copyOf(optionValues);
    }
}
