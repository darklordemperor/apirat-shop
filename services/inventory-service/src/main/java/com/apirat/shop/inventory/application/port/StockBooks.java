package com.apirat.shop.inventory.application.port;

import com.apirat.shop.inventory.domain.model.ReservationStatus;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** What was recorded about many checkouts and orders, to compare it with what should have been. */
public interface StockBooks {

    /** By checkout. */
    Map<UUID, Reserved> findReservations(Collection<UUID> checkoutIds);

    /**
     * By order, and only those whose sale is in the history, which older ones are not: the units that came back when the
     * order was cancelled, by variant. Nothing that came back after {@code until}.
     */
    Map<UUID, Map<UUID, Integer>> findUnitsBack(Collection<UUID> orderIds, Instant until);

    /** Variants whose reserved units are not those of the open checkouts, or whose stock is not that of the history. */
    int countMismatches();

    record Reserved(ReservationStatus status, Map<UUID, Integer> units, Instant changedAt) {
    }
}
