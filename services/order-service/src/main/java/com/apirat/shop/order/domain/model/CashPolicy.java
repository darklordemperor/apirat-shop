package com.apirat.shop.order.domain.model;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * Who can pay on delivery. A parcel that comes back costs the seller, so neither expensive goods nor customers who did
 * not accept {@code maxNotAccepted} parcels {@code within} some time.
 */
public record CashPolicy(BigDecimal limit, int maxNotAccepted, Duration within) {

    public enum Refusal {
        TOO_EXPENSIVE,
        PARCELS_NOT_ACCEPTED
    }

    /** Null when the customer can pay on delivery. */
    public Refusal refusal(BigDecimal total, int notAccepted) {
        if (notAccepted >= maxNotAccepted) {
            return Refusal.PARCELS_NOT_ACCEPTED;
        }
        return total.compareTo(limit) > 0 ? Refusal.TOO_EXPENSIVE : null;
    }
}
