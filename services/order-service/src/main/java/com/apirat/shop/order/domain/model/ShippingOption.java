package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;

/**
 * One way in which a shop sends orders. {@code baseFee} is for the first kilogram in and around Bangkok.
 */
public record ShippingOption(
        Carrier carrier,
        BigDecimal baseFee,
        BigDecimal upcountryExtra,
        BigDecimal remoteExtra,
        BigDecimal extraKgFee
) {
    private static final int GRAMS_PER_KG = 1000;

    /** Every further kilogram that is begun counts. */
    public BigDecimal feeFor(ShippingZone zone, int grams) {
        BigDecimal distance = switch (zone) {
            case BANGKOK_AREA -> BigDecimal.ZERO;
            case UPCOUNTRY -> upcountryExtra;
            case REMOTE -> remoteExtra;
        };
        int extraKg = Math.max(0, Math.ceilDiv(grams, GRAMS_PER_KG) - 1);
        return baseFee.add(distance).add(extraKgFee.multiply(BigDecimal.valueOf(extraKg)));
    }
}
