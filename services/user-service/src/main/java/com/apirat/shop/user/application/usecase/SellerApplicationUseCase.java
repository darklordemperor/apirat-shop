package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.user.application.port.EventOutbox;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.SellerApplicationRepository;
import com.apirat.shop.user.application.port.SellerApplicationRepository.ApplicationWithApplicant;
import com.apirat.shop.user.application.port.TransactionRunner;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.model.SellerApplication;
import com.apirat.shop.user.domain.model.SellerApplicationStatus;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Customers apply to open a shop; admins approve or reject.
 */
public class SellerApplicationUseCase {

    private final SellerApplicationRepository applications;
    private final UserAccountRepository users;
    private final IdentityProvider identityProvider;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public SellerApplicationUseCase(
            SellerApplicationRepository applications,
            UserAccountRepository users,
            IdentityProvider identityProvider,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.applications = applications;
        this.users = users;
        this.identityProvider = identityProvider;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public SellerApplication submit(
            UUID userId,
            String shopName,
            String description,
            String phone,
            String pickupAddress
    ) {
        SellerApplication application = SellerApplication.submit(
                userId, shopName, description, phone, pickupAddress, Instant.now(clock));
        applications.insert(application);
        return application;
    }

    public Optional<SellerApplication> findLatest(UUID userId) {
        return applications.findLatestByUserId(userId);
    }

    public List<ApplicationWithApplicant> list(SellerApplicationStatus statusOrNull, int limit, int offset) {
        return applications.findAll(statusOrNull, Math.clamp(limit, 1, 100), Math.max(0, offset));
    }

    public SellerApplication approve(UUID applicationId, String reviewerSub) {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            SellerApplication approved =
                    review(applicationId, SellerApplicationStatus.APPROVED, null, reviewerSub, now);
            UserAccount applicant = users.findByIdForUpdate(approved.userId())
                    .orElseThrow(() -> new ResourceNotFoundException("Applicant account not found"));
            if (applicant.blocked()) {
                throw new BusinessConflictException("Applicant account is blocked");
            }

            outbox.append(
                    SellerApprovedEvent.TOPIC,
                    "seller-application",
                    applicant.id().toString(),
                    now,
                    new SellerApprovedEvent(
                            applicant.id(),
                            applicant.keycloakSub(),
                            approved.id(),
                            approved.shopName(),
                            approved.description(),
                            approved.phone(),
                            approved.pickupAddress(),
                            now));
            // Last step on purpose: if it fails everything above rolls back, and if the commit fails
            // the application stays PENDING so the admin can retry this idempotent call.
            identityProvider.grantSellerRole(applicant.keycloakSub());
            return approved;
        });
    }

    public SellerApplication reject(UUID applicationId, String reviewerSub, String reason) {
        return transactions.inTransaction(() -> review(
                applicationId, SellerApplicationStatus.REJECTED, reason, reviewerSub, Instant.now(clock)));
    }

    private SellerApplication review(
            UUID applicationId,
            SellerApplicationStatus decision,
            String reason,
            String reviewerSub,
            Instant now
    ) {
        return applications.review(applicationId, decision, reason, reviewerSub, now)
                .orElseThrow(() -> applications.findById(applicationId)
                        .<RuntimeException>map(existing -> new BusinessConflictException(
                                "Application was already reviewed: " + existing.status()))
                        .orElseGet(() -> new ResourceNotFoundException("Seller application not found")));
    }
}
