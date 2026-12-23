package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.SellerApprovedEvent;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.IdentityProvider;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.SellerApplicationRepository;
import com.apirat.shop.user.application.port.SellerApplicationRepository.ApplicationWithApplicant;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.exception.ResourceNotFoundException;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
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
    private final ShopStaffUseCase staff;
    private final NotificationRepository notifications;
    private final AdminActionLog actions;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public SellerApplicationUseCase(
            SellerApplicationRepository applications,
            UserAccountRepository users,
            IdentityProvider identityProvider,
            ShopStaffUseCase staff,
            NotificationRepository notifications,
            AdminActionLog actions,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.applications = applications;
        this.users = users;
        this.identityProvider = identityProvider;
        this.staff = staff;
        this.notifications = notifications;
        this.actions = actions;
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

    public SellerApplication approve(UUID applicationId, Admin reviewer) {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            SellerApplication approved =
                    review(applicationId, SellerApplicationStatus.APPROVED, null, reviewer, now);
            UserAccount applicant = requireApplicant(approved);
            if (applicant.blocked()) {
                throw new BusinessConflictException("applicant-blocked", "Applicant account is blocked");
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
            // Whoever has a shop works for no other
            staff.leaveAll(applicant.keycloakSub(), now);
            notifications.insert(Notification.aboutShop(
                    applicant.keycloakSub(), NotificationKind.SHOP_APPROVED, approved.shopName(), now));
            // Last step on purpose: if it fails everything above rolls back, and if the commit fails
            // the application stays PENDING so the admin can retry this idempotent call.
            identityProvider.grantSellerRole(applicant.keycloakSub());
            return approved;
        });
    }

    public SellerApplication reject(UUID applicationId, Admin reviewer, String reason) {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            SellerApplication rejected =
                    review(applicationId, SellerApplicationStatus.REJECTED, reason, reviewer, now);
            notifications.insert(Notification.aboutShop(
                    requireApplicant(rejected).keycloakSub(), NotificationKind.SHOP_REJECTED, rejected.shopName(), now));
            return rejected;
        });
    }

    private UserAccount requireApplicant(SellerApplication application) {
        return users.findByIdForUpdate(application.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Applicant account not found"));
    }

    private SellerApplication review(
            UUID applicationId,
            SellerApplicationStatus decision,
            String reason,
            Admin reviewer,
            Instant now
    ) {
        SellerApplication reviewed = applications.review(applicationId, decision, reason, reviewer.keycloakSub(), now)
                .orElseThrow(() -> applications.findById(applicationId)
                        .<RuntimeException>map(existing -> new BusinessConflictException(
                                "already-reviewed", "Application was already reviewed: " + existing.status()))
                        .orElseGet(() -> new ResourceNotFoundException("Seller application not found")));
        actions.append(reviewer, "SELLER_" + decision, new Target(applicationId, reviewed.shopName()), reason, now);
        return reviewed;
    }
}
