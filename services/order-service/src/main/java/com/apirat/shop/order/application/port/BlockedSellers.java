package com.apirat.shop.order.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Which users an admin blocked, and what they still have to deliver.
 */
public interface BlockedSellers {

    /** Ignores a change that is older than the one already known. */
    void save(String keycloakSub, boolean blocked, Instant changedAt);

    /** Checkouts waiting for payment that contain an order of a blocked seller. */
    List<UUID> findUnpaidCheckouts(int limit);

    List<UUID> findPaidOrders(int limit);
}
