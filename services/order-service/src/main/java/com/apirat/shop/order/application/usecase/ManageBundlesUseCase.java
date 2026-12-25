package com.apirat.shop.order.application.usecase;

import com.apirat.shop.order.application.port.BundleRepository;
import com.apirat.shop.order.application.port.BundleRepository.BundleUse;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.Bundle;
import com.apirat.shop.order.domain.model.BundleKind;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Like coupons, a bundle never changes after it was created; it can only be stopped and resumed. */
public class ManageBundlesUseCase {

    /** Every checkout looks at all of them. */
    static final int MAX_PER_SHOP = 20;

    private final BundleRepository bundles;
    private final CatalogClient catalog;
    private final Clock clock;

    public ManageBundlesUseCase(BundleRepository bundles, CatalogClient catalog, Clock clock) {
        this.bundles = bundles;
        this.catalog = catalog;
        this.clock = clock;
    }

    /** See {@link Bundle}. */
    public record Terms(
            String name,
            BundleKind kind,
            List<UUID> productIds,
            Integer minQuantity,
            int percent,
            Instant startsAt,
            Instant expiresAt) {}

    /** What customers get right now in a shop, or only for one of its products. */
    public List<Bundle> listRunning(UUID shopId, UUID productId) {
        return bundles.findRunning(List.of(shopId), Instant.now(clock)).stream()
                .filter(bundle -> productId == null || bundle.covers(productId))
                .toList();
    }

    public List<BundleUse> listForSeller(String sellerKeycloakSub) {
        return bundles.findBySeller(sellerKeycloakSub);
    }

    /** Products of other shops do no harm: a bundle looks only at what is bought from its own shop. */
    public Bundle create(String sellerKeycloakSub, Terms terms) {
        UUID shopId =
                catalog.findOwnShopId().orElseThrow(() -> new ResourceNotFoundException("You do not have a shop yet"));
        Bundle bundle = new Bundle(
                UUID.randomUUID(),
                shopId,
                sellerKeycloakSub,
                terms.name(),
                terms.kind(),
                terms.productIds(),
                terms.minQuantity(),
                terms.percent(),
                terms.startsAt(),
                terms.expiresAt(),
                true,
                Instant.now(clock));
        if (!bundles.insert(bundle, MAX_PER_SHOP)) {
            throw new BusinessConflictException(
                    "too-many-bundles", "A shop can have %d promotions at a time".formatted(MAX_PER_SHOP));
        }
        return bundle;
    }

    public void setActive(String sellerKeycloakSub, UUID id, boolean active) {
        if (!bundles.setActive(id, sellerKeycloakSub, active, Instant.now(clock))) {
            throw new ResourceNotFoundException("Promotion not found");
        }
    }
}
