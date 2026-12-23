package com.apirat.shop.catalog.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** What the reviews of a product say in total: how many there are and the sum of their stars. */
public record Rating(int count, int sum) {

    /** With one decimal; null without reviews. */
    public BigDecimal average() {
        return count == 0 ? null : BigDecimal.valueOf(sum).divide(BigDecimal.valueOf(count), 1, RoundingMode.HALF_UP);
    }
}
