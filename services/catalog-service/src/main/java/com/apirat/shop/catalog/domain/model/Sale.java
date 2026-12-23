package com.apirat.shop.catalog.domain.model;

import java.time.Instant;

/**
 * When the sale prices of a product count. {@code endsAt} is the first moment with the regular prices again.
 */
public record Sale(Instant startsAt, Instant endsAt) {

    public boolean runsAt(Instant moment) {
        return !moment.isBefore(startsAt) && moment.isBefore(endsAt);
    }
}
