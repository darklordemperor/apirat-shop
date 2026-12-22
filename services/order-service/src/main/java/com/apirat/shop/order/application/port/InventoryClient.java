package com.apirat.shop.order.application.port;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface InventoryClient {

    /**
     * Sellable units by variant id; variants without a stock record are left out.
     *
     * @throws DownstreamUnavailableException when inventory-service does not answer
     */
    Map<UUID, Integer> findAvailability(Collection<UUID> variantIds);
}
