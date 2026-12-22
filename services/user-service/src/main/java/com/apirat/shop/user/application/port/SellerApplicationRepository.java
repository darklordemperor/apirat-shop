package com.apirat.shop.user.application.port;

import com.apirat.shop.user.domain.model.SellerApplication;
import com.apirat.shop.user.domain.model.SellerApplicationStatus;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SellerApplicationRepository {

    /**
     * @throws com.apirat.shop.user.domain.exception.BusinessConflictException
     *         when the user already has a pending or approved application
     */
    void insert(SellerApplication application);

    Optional<SellerApplication> findById(UUID id);

    Optional<SellerApplication> findLatestByUserId(UUID userId);

    List<ApplicationWithApplicant> findAll(SellerApplicationStatus statusOrNull, int limit, int offset);

    /**
     * Conditional update: succeeds only while the application is still PENDING.
     */
    Optional<SellerApplication> review(
            UUID id,
            SellerApplicationStatus decision,
            String rejectionReason,
            String reviewedBy,
            Instant reviewedAt
    );

    record ApplicationWithApplicant(SellerApplication application, String username, String email) {
    }
}
