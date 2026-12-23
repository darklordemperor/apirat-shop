package com.apirat.shop.catalog.domain.model;

import java.math.BigDecimal;

/**
 * One way to send an order. {@code baseFee} is for the first kilogram in and around Bangkok; every further kilogram that
 * is begun costs {@code extraKgFee}. order-service does the calculation.
 */
public record ShippingOption(
        Carrier carrier,
        BigDecimal baseFee,
        BigDecimal upcountryExtra,
        BigDecimal remoteExtra,
        BigDecimal extraKgFee
) {
}
