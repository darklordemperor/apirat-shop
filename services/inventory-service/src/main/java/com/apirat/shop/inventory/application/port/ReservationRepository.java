package com.apirat.shop.inventory.application.port;

import com.apirat.shop.inventory.domain.model.ReservationStatus;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public interface ReservationRepository {

    /** Returns false when the checkout already has a reservation. */
    boolean insert(UUID checkoutId, ReservationStatus status, Map<UUID, Integer> quantities, Instant createdAt);

    /** Moves RESERVED to a final status. Returns false when nothing is currently reserved. */
    boolean close(UUID checkoutId, ReservationStatus finalStatus, Instant updatedAt);

    Map<UUID, Integer> findQuantities(UUID checkoutId);
}
