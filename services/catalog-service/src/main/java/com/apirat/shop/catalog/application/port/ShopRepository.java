package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Holiday;
import com.apirat.shop.catalog.domain.model.ShippingOption;
import com.apirat.shop.catalog.domain.model.Shop;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ShopRepository {

    Optional<Shop> findById(UUID id);

    Optional<Shop> findByOwner(String ownerKeycloakSub);

    /** {@code freeFrom} is null when the shop never sends for free. */
    Shop updateShipping(UUID id, List<ShippingOption> options, BigDecimal freeFrom, Instant updatedAt);

    Shop updateProfile(UUID id, String name, String description, Instant updatedAt);

    /** {@code holiday} is null for none. */
    Shop updateHoliday(UUID id, Holiday holiday, Instant updatedAt);

    /** Adds the shop to Apirat Mall or takes it out. */
    Shop setMall(UUID id, boolean mall, Instant updatedAt);

    /** Serializes approval and block events of one user until the current transaction ends. */
    void lockOwner(UUID ownerUserId);

    /** Creates the shop, applying a block that was received before the approval. */
    void insertApproved(
            UUID id,
            UUID ownerUserId,
            String ownerKeycloakSub,
            String name,
            String description,
            Instant approvedAt
    );

    /** Stores the owner's block state unless a newer one is already known, and mirrors it to the shop. */
    void applyOwnerBlockState(UUID ownerUserId, boolean blocked, Instant changedAt);
}
