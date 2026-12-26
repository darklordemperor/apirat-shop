package com.apirat.shop.catalog.domain.model;

import java.time.Instant;

/**
 * When the sale prices of a product count. {@code endsAt} is the first moment with the regular prices again, unless
 * all units were ordered before. {@code quantity} is how many units there are, of all variants together, and
 * {@code perCustomer} how many one customer gets; null without such a limit. {@code claimed} units are taken.
 */
public record Sale(Instant startsAt, Instant endsAt, Integer quantity, Integer perCustomer, int claimed) {

    public Sale(Instant startsAt, Instant endsAt, Integer quantity, Integer perCustomer) {
        this(startsAt, endsAt, quantity, perCustomer, 0);
    }

    public boolean runsAt(Instant moment) {
        return !moment.isBefore(startsAt) && moment.isBefore(endsAt) && (quantity == null || claimed < quantity);
    }

    /** Null when the sale is not limited. */
    public Integer left() {
        return quantity == null ? null : Math.max(0, quantity - claimed);
    }

    /** A sale that starts at the same moment is the same sale, so what was ordered still counts. */
    Sale continuing(Sale earlier) {
        return earlier != null && earlier.startsAt.equals(startsAt)
                ? new Sale(startsAt, endsAt, quantity, perCustomer, earlier.claimed)
                : this;
    }
}
