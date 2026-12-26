package com.apirat.shop.catalog.domain.model;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A sellable combination with its own price. {@code optionValues} holds one value per option group,
 * in group order, and is empty for the default variant of a product without options. {@code price} is the regular one;
 * {@code salePrice} counts during the sale of the product and is null for a variant that takes no part in it.
 */
public record ProductVariant(UUID id, String sku, BigDecimal price, BigDecimal salePrice, List<String> optionValues) {

    public ProductVariant {
        optionValues = List.copyOf(optionValues);
    }
}
