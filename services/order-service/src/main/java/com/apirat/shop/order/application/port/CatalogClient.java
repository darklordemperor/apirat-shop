package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.VariantSnapshot;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CatalogClient {

    /**
     * Current data by variant id; unknown ids are left out.
     *
     * @throws DownstreamUnavailableException when catalog-service does not answer
     */
    List<VariantSnapshot> findVariants(Collection<UUID> variantIds);

    /**
     * The shop of the signed-in seller; empty when there is none.
     *
     * @throws DownstreamUnavailableException when catalog-service does not answer
     */
    Optional<UUID> findOwnShopId();
}
