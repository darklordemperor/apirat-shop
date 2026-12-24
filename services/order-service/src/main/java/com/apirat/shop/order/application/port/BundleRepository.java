package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Bundle;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface BundleRepository {

    /** {@code orders} and {@code discount}: how many sold orders it was used in, and what it took off them. */
    record BundleUse(Bundle bundle, int orders, BigDecimal discount) {
    }

    /** False when the shop already has {@code limit} bundles that did not end. */
    boolean insert(Bundle bundle, int limit);

    /** Those customers get right now. */
    List<Bundle> findRunning(Collection<UUID> shopIds, Instant now);

    /** Newest first. */
    List<BundleUse> findBySeller(String sellerKeycloakSub);

    /** False when the seller has no such bundle. */
    boolean setActive(UUID id, String sellerKeycloakSub, boolean active, Instant now);
}
