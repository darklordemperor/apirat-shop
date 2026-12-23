package com.apirat.shop.order.application.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Who ordered how many units of a limited sale. */
public interface SaleClaimRepository {

    /**
     * Takes units without looking at the limits. Nobody else gets any of the same sale until the transaction ends, so
     * the caller can compare and roll back.
     */
    Quota claim(UUID orderId, UUID productId, Instant saleStartsAt, int quantity);

    /** With the units of the current transaction. */
    int countOf(String customerKeycloakSub, UUID productId, Instant saleStartsAt);

    /** Gives back what cancelled orders took, once. */
    List<Quota> release(Collection<UUID> orderIds, Instant now);

    /** {@code claimed} is how many units are taken now, by everybody. */
    record Quota(UUID productId, Instant saleStartsAt, int claimed, long revision) {
    }
}
