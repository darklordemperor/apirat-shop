package com.apirat.shop.user.application.usecase;

import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.SubscriptionRenewalRepository;
import com.apirat.shop.user.application.port.SubscriptionRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase.Settings;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.model.BillingPeriod;
import com.apirat.shop.user.domain.model.MembershipTier;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import com.apirat.shop.user.domain.model.PurchaseKind;
import com.apirat.shop.user.domain.model.PurchaseStatus;
import com.apirat.shop.user.domain.model.SubscriptionPurchase;
import com.apirat.shop.user.domain.model.SubscriptionRenewal;
import com.apirat.shop.user.domain.model.SubscriptionRenewal.Notice;
import com.apirat.shop.user.domain.model.SubscriptionTerm;
import com.apirat.shop.user.domain.model.UserAccount;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Buys the next term from the wallet of customers who asked for that. They are always told before, and what is charged is
 * what they were told. Like all changes of a subscription, it happens under the lock of the user row.
 */
public class RenewSubscriptionUseCase {

    private static final Duration LOOK_AHEAD = Duration.ofDays(7);
    private static final int BATCH = 100;

    private final SubscriptionRepository subscriptions;
    private final SubscriptionRenewalRepository renewals;
    private final UserAccountRepository users;
    private final NotificationRepository notifications;
    private final SubscriptionUseCase purchases;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Settings settings;

    public RenewSubscriptionUseCase(
            SubscriptionRepository subscriptions,
            SubscriptionRenewalRepository renewals,
            UserAccountRepository users,
            NotificationRepository notifications,
            SubscriptionUseCase purchases,
            TransactionRunner transactions,
            Clock clock,
            Settings settings) {
        this.subscriptions = subscriptions;
        this.renewals = renewals;
        this.users = users;
        this.notifications = notifications;
        this.purchases = purchases;
        this.transactions = transactions;
        this.clock = clock;
        this.settings = settings;
    }

    /** What is charged next and when, or what would be if it were {@code active}. */
    public record NextCharge(
            boolean active,
            MembershipTier tier,
            BillingPeriod period,
            BigDecimal amount,
            Instant chargesAt,
            boolean failed) {}

    /** Empty for somebody without a membership. */
    public Optional<NextCharge> getNextCharge(UUID userId) {
        Instant now = Instant.now(clock);
        Optional<SubscriptionRenewal> renewal = renewals.find(userId);
        return subscriptions
                .findLastTerm(userId)
                .filter(last -> renewal.isPresent() || now.isBefore(last.endsAt()))
                .map(last -> {
                    Optional<SubscriptionRenewal> told = renewal.filter(active -> active.hasToldAbout(last));
                    Notice notice = told.map(SubscriptionRenewal::notice).orElseGet(() -> notice(last, now));
                    return new NextCharge(
                            renewal.isPresent(),
                            notice.tier(),
                            notice.period(),
                            notice.price(),
                            notice.nextAttemptAt(),
                            told.isPresent() && told.get().failed());
                });
    }

    public void switchOn(UserAccount user) {
        transactions.inTransaction(() -> {
            users.findByIdForUpdate(user.id()).orElseThrow();
            Instant now = Instant.now(clock);
            subscriptions
                    .findLastTerm(user.id())
                    .filter(last -> now.isBefore(last.endsAt()))
                    .orElseThrow(() -> new BusinessConflictException(
                            "no-membership", "There is no membership that could be renewed"));
            renewals.switchOn(user.id(), now);
            return null;
        });
    }

    /** Also stops a charge that is on its way; mock-payment-service pays it back if it is too late for that. */
    public void switchOff(UserAccount user) {
        transactions.inTransaction(() -> {
            users.findByIdForUpdate(user.id()).orElseThrow();
            renewals.switchOff(user.id());
            subscriptions
                    .findPendingPurchase(user.id())
                    .filter(SubscriptionPurchase::renewal)
                    .ifPresent(purchase -> purchases.cancel(user, purchase, Instant.now(clock)));
            return null;
        });
    }

    /** For {@link #renew}, one by one: a problem with one customer must not stop the others. */
    public List<UUID> findDue() {
        Instant now = Instant.now(clock);
        return renewals.findDue(now.plus(LOOK_AHEAD), now, BATCH);
    }

    public void renew(UUID userId) {
        transactions.inTransaction(() -> {
            UserAccount user = users.findByIdForUpdate(userId).orElseThrow();
            // Read again under the lock: another instance may have done it, or the customer changed something
            Optional<SubscriptionRenewal> renewal = renewals.find(userId);
            if (renewal.isPresent()) {
                doNextStep(
                        user, renewal.get(), subscriptions.findLastTerm(userId).orElseThrow(), Instant.now(clock));
            }
            return null;
        });
    }

    private void doNextStep(UserAccount user, SubscriptionRenewal renewal, SubscriptionTerm last, Instant now) {
        switch (renewal.stepAt(last, now)) {
            case WAIT -> {
                // Done by somebody else meanwhile
            }
            case TELL -> {
                Notice notice = notice(last, now);
                renewals.save(renewal.told(notice));
                tell(user, NotificationKind.MEMBERSHIP_RENEWS_SOON, last, notice.price(), now);
            }
            case CHARGE -> charge(user, renewal, last, now);
            case GIVE_UP -> {
                renewals.switchOff(user.id());
                tell(user, NotificationKind.MEMBERSHIP_ENDED, last, null, now);
            }
        }
    }

    private void charge(UserAccount user, SubscriptionRenewal renewal, SubscriptionTerm last, Instant now) {
        Optional<SubscriptionPurchase> pending = subscriptions.findPendingPurchase(user.id());
        if (pending.isPresent() && pending.get().isPayableAt(now)) {
            // The customer is buying something right now. That may be the next term.
            renewals.save(renewal.triedAgainAt(pending.get().expiresAt()));
            return;
        }
        pending.ifPresent(expired -> purchases.cancel(user, expired, now));
        SubscriptionRenewal charged = renewal.chargedAt(now);
        renewals.save(charged);
        Notice notice = renewal.notice();
        purchases.open(
                user,
                new SubscriptionPurchase(
                        UUID.randomUUID(),
                        user.id(),
                        last.isRunningAt(now) ? PurchaseKind.NEXT_TERM : PurchaseKind.START,
                        notice.tier(),
                        notice.period(),
                        notice.price(),
                        notice.price(),
                        null,
                        PurchaseStatus.PENDING_PAYMENT,
                        // Long enough for a payment service that is down for a while
                        charged.notice().nextAttemptAt(),
                        now,
                        true),
                now);
    }

    private Notice notice(SubscriptionTerm last, Instant now) {
        return SubscriptionRenewal.noticeAt(last, settings.plans().get(last.tier()), now);
    }

    private void tell(UserAccount user, NotificationKind kind, SubscriptionTerm term, BigDecimal price, Instant now) {
        notifications.insert(Notification.aboutMembership(user.keycloakSub(), kind, term.tier(), price, now));
    }
}
