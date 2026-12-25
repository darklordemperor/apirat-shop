package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.MallApplicationRepository;
import com.apirat.shop.catalog.application.port.MallApplicationRepository.ApplicationWithShop;
import com.apirat.shop.catalog.application.port.ShopRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.exception.SellerBlockedException;
import com.apirat.shop.catalog.domain.model.MallApplication;
import com.apirat.shop.catalog.domain.model.MallApplicationStatus;
import com.apirat.shop.catalog.domain.model.Shop;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Shops apply to join Apirat Mall; admins approve, reject or later remove them. Orders already placed keep the
 * discount they got.
 */
public class ManageMallUseCase {

    private final MallApplicationRepository applications;
    private final ShopRepository shops;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageMallUseCase(
            MallApplicationRepository applications,
            ShopRepository shops,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.applications = applications;
        this.shops = shops;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public MallApplication apply(String sellerSub, String statement) {
        Shop shop = getShop(sellerSub);
        if (shop.sellerBlocked()) {
            throw new SellerBlockedException();
        }
        MallApplication application = MallApplication.submit(shop.id(), statement, Instant.now(clock));
        applications.insert(application);
        return application;
    }

    public Optional<MallApplication> findLatest(String sellerSub) {
        return applications.findLatestByShop(getShop(sellerSub).id());
    }

    public List<ApplicationWithShop> list(MallApplicationStatus status, int limit, int offset) {
        return applications.findAll(status, Math.clamp(limit, 1, 100), Math.max(0, offset));
    }

    public MallApplication approve(UUID applicationId, Admin admin) {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            MallApplication approved = decide(
                    applicationId, MallApplicationStatus.PENDING, MallApplicationStatus.APPROVED, null, admin, now);
            if (shops.setMall(approved.shopId(), true, now).sellerBlocked()) {
                throw new BusinessConflictException("seller-is-blocked", "The seller of this shop is blocked");
            }
            return approved;
        });
    }

    public MallApplication reject(UUID applicationId, Admin admin, String reason) {
        return transactions.inTransaction(() -> decide(
                applicationId,
                MallApplicationStatus.PENDING,
                MallApplicationStatus.REJECTED,
                reason,
                admin,
                Instant.now(clock)));
    }

    /** Takes an approved shop out of Apirat Mall. */
    public MallApplication revoke(UUID applicationId, Admin admin, String reason) {
        return transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            MallApplication revoked = decide(
                    applicationId, MallApplicationStatus.APPROVED, MallApplicationStatus.REVOKED, reason, admin, now);
            shops.setMall(revoked.shopId(), false, now);
            return revoked;
        });
    }

    private MallApplication decide(
            UUID applicationId,
            MallApplicationStatus from,
            MallApplicationStatus to,
            String reason,
            Admin admin,
            Instant now) {
        MallApplication decided = applications
                .decide(applicationId, from, to, reason, admin.keycloakSub(), now)
                .orElseThrow(() -> applications
                        .findById(applicationId)
                        .<RuntimeException>map(existing -> new BusinessConflictException(
                                "already-reviewed", "Application is " + existing.status() + ", not " + from))
                        .orElseGet(() -> new ResourceNotFoundException("Mall application not found")));
        String shopName = shops.findById(decided.shopId()).map(Shop::name).orElseThrow();
        actions.append(admin, "MALL_" + to, new Target(decided.shopId(), shopName), reason, now);
        return decided;
    }

    private Shop getShop(String sellerSub) {
        return shops.findByOwner(sellerSub)
                .orElseThrow(() -> new ResourceNotFoundException("You do not have a shop yet"));
    }
}
