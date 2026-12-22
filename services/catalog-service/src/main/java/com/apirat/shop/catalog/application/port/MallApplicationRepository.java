package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.MallApplication;
import com.apirat.shop.catalog.domain.model.MallApplicationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MallApplicationRepository {

    /**
     * @throws com.apirat.shop.catalog.domain.exception.BusinessConflictException
     *         when the shop already has a pending or approved application
     */
    void insert(MallApplication application);

    Optional<MallApplication> findById(UUID id);

    Optional<MallApplication> findLatestByShop(UUID shopId);

    /** Oldest first. */
    List<ApplicationWithShop> findAll(MallApplicationStatus status, int limit, int offset);

    /** Conditional update: empty when the application is not in the {@code from} status. */
    Optional<MallApplication> decide(
            UUID id,
            MallApplicationStatus from,
            MallApplicationStatus to,
            String reason,
            String decidedBy,
            Instant decidedAt
    );

    record ApplicationWithShop(MallApplication application, String shopName, String shopDescription) {
    }
}
