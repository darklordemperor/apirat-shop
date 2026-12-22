package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;

public record PricedLine(VariantSnapshot variant, int quantity) {

    public BigDecimal total() {
        return variant.price().multiply(BigDecimal.valueOf(quantity));
    }
}
