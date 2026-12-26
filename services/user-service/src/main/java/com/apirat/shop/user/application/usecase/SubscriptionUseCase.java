package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.application.port.SubscriptionRenewalRepository;
import com.apirat.shop.user.application.port.SubscriptionRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.model.BillingPeriod;
import com.apirat.shop.user.domain.model.MembershipTier;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import com.apirat.shop.user.domain.model.PurchaseKind;
import com.apirat.shop.user.domain.model.PurchaseStatus;
import com.apirat.shop.user.domain.model.Subscription;
import com.apirat.shop.user.domain.model.SubscriptionPlan;
import com.apirat.shop.user.domain.model.SubscriptionPurchase;
import com.apirat.shop.user.domain.model.SubscriptionTerm;
import com.apirat.shop.user.domain.model.SubscriptionTerm.QuotaMonth;
import com.apirat.shop.user.domain.model.UserAccount;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Customers buy membership terms; mock-payment-service collects the money. Changes of one user are serialized
 * by locking the user row.
 */
public class SubscriptionUseCase {

    private final SubscriptionRepository subscriptions;
    private final SubscriptionRenewalRepository renewals;
    private final NotificationRepository notifications;
    private final UserAccountRepository users;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Settings settings;

    public SubscriptionUseCase(
            SubscriptionRepository subscriptions,
            SubscriptionRenewalRepository renewals,
            NotificationRepository notifications,
            UserAccountRepository users,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            Settings settings) {
        this.subscriptions = subscriptions;
        this.renewals = renewals;
        this.notifications = notifications;
        this.users = users;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.settings = settings;
    }

    /** {@code zone} decides when a calendar month ends. */
    public record Settings(Map<MembershipTier, SubscriptionPlan> plans, Duration paymentWindow, ZoneId zone) {

        public Settings {
            for (MembershipTier tier : MembershipTier.values()) {
                if (!plans.containsKey(tier)) {
                    throw new IllegalArgumentException("No subscription plan configured for " + tier);
                }
            }
        }
    }

    /** {@code next} is the term already paid in advance; {@code payable} the purchase waiting for payment. */
    public record Overview(
            Optional<SubscriptionTerm> current,
            Optional<SubscriptionTerm> next,
            Optional<SubscriptionPurchase> payable,
            List<SubscriptionPlan> plans,
            List<Subscription.Offer> offers) {}

    /** What the running term allows this month. */
    public record Membership(MembershipTier tier, int monthlyCouponQuota, QuotaMonth month) {}

    public Overview getOverview(UUID userId) {
        Instant now = Instant.now(clock);
        Subscription subscription = subscriptions.findSubscription(userId, now);
        List<SubscriptionPlan> plans = Arrays.stream(MembershipTier.values())
                .map(settings.plans()::get)
                .toList();
        List<Subscription.Offer> offers = plans.stream()
                .flatMap(plan -> Arrays.stream(BillingPeriod.values())
                        .flatMap(period -> subscription.offer(plan, period, now, settings.zone()).stream()))
                .toList();
        return new Overview(
                subscription.current(now),
                subscription.next(now),
                subscriptions
                        .findPendingPurchase(userId)
                        .filter(purchase -> !purchase.renewal() && purchase.isPayableAt(now)),
                plans,
                offers);
    }

    public Optional<Membership> findMembership(String keycloakSub) {
        Instant now = Instant.now(clock);
        return users.findByKeycloakSub(keycloakSub)
                .flatMap(user -> subscriptions.findSubscription(user.id(), now).current(now))
                .map(term -> new Membership(
                        term.tier(),
                        settings.plans().get(term.tier()).monthlyCouponQuota(),
                        term.quotaMonthAt(now, settings.zone())));
    }

    /**
     * Fixes the price and opens its payment. Replaces a purchase that was not paid yet; if that one is being
     * paid at this very moment, mock-payment-service refunds it.
     */
    public SubscriptionPurchase startPurchase(UserAccount user, MembershipTier tier, BillingPeriod period) {
        return transactions.inTransaction(() -> {
            users.findByIdForUpdate(user.id()).orElseThrow();
            Instant now = Instant.now(clock);
            Subscription subscription = subscriptions.findSubscription(user.id(), now);
            Subscription.Offer offer = subscription
                    .offer(settings.plans().get(tier), period, now, settings.zone())
                    .orElseThrow(() ->
                            new BusinessConflictException("plan-unavailable", "This plan cannot be bought right now"));

            subscriptions.findPendingPurchase(user.id()).ifPresent(replaced -> cancel(user, replaced, now));
            boolean upgrade = offer.kind() == PurchaseKind.UPGRADE;
            Instant paymentDeadline = now.plus(settings.paymentWindow());
            SubscriptionPurchase purchase = new SubscriptionPurchase(
                    UUID.randomUUID(),
                    user.id(),
                    offer.kind(),
                    tier,
                    period,
                    offer.amount(),
                    offer.fullPrice(),
                    upgrade ? subscription.current(now).orElseThrow().id() : null,
                    PurchaseStatus.PENDING_PAYMENT,
                    // There is nothing left to upgrade once the term has ended
                    upgrade && offer.endsAt().isBefore(paymentDeadline) ? offer.endsAt() : paymentDeadline,
                    now,
                    false);
            open(user, purchase, now);
            return purchase;
        });
    }

    void open(UserAccount user, SubscriptionPurchase purchase, Instant now) {
        subscriptions.insertPurchase(purchase);
        publish(user, purchase, SubscriptionPurchaseChangedEvent.Status.OPENED, now);
    }

    void cancel(UserAccount user, SubscriptionPurchase purchase, Instant now) {
        subscriptions.decidePurchase(purchase.id(), PurchaseStatus.CANCELLED, now);
        publish(user, purchase, SubscriptionPurchaseChangedEvent.Status.CANCELLED, now);
    }

    /** Payments of checkouts arrive here too and are ignored. */
    public void onPaymentDecided(UUID eventId, PaymentDecidedEvent event) {
        Optional<SubscriptionPurchase> known = subscriptions.findPurchase(event.checkoutId());
        if (known.isEmpty()) {
            return;
        }
        SubscriptionPurchase purchase = known.get();
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (!processedEvents.markProcessed(eventId, PaymentDecidedEvent.TOPIC, now)) {
                return null;
            }
            UserAccount user = users.findByIdForUpdate(purchase.userId()).orElseThrow();
            PurchaseStatus decision = event.succeeded() ? PurchaseStatus.PAID : PurchaseStatus.FAILED;
            if (subscriptions.decidePurchase(purchase.id(), decision, now)) {
                if (event.succeeded()) {
                    activate(purchase, now);
                }
                if (purchase.renewal()) {
                    tellAboutRenewal(user, purchase, event.succeeded(), now);
                }
            }
            return null;
        });
    }

    /** Of the charges that fail day after day, only the first is news. */
    private void tellAboutRenewal(UserAccount user, SubscriptionPurchase purchase, boolean succeeded, Instant now) {
        if (succeeded || renewals.markFailed(user.id())) {
            notifications.insert(Notification.aboutMembership(
                    user.keycloakSub(),
                    succeeded ? NotificationKind.MEMBERSHIP_RENEWED : NotificationKind.MEMBERSHIP_NOT_PAID,
                    purchase.tier(),
                    purchase.amount(),
                    now));
        }
    }

    private void activate(SubscriptionPurchase purchase, Instant now) {
        if (purchase.kind() == PurchaseKind.UPGRADE) {
            SubscriptionTerm term =
                    subscriptions.findTerm(purchase.upgradedTermId()).orElseThrow();
            subscriptions.updateTerm(term.upgradedTo(purchase.tier(), purchase.fullPrice()), now);
            return;
        }
        Instant startsAt =
                subscriptions.findSubscription(purchase.userId(), now).nextStart(now);
        subscriptions.insertTerm(
                SubscriptionTerm.startingAt(
                        startsAt,
                        purchase.userId(),
                        purchase.tier(),
                        purchase.period(),
                        purchase.fullPrice(),
                        settings.zone()),
                now);
    }

    private void publish(
            UserAccount user,
            SubscriptionPurchase purchase,
            SubscriptionPurchaseChangedEvent.Status status,
            Instant now) {
        outbox.append(
                SubscriptionPurchaseChangedEvent.TOPIC,
                "subscription-purchase",
                purchase.id().toString(),
                now,
                new SubscriptionPurchaseChangedEvent(
                        purchase.id(),
                        user.keycloakSub(),
                        status,
                        purchase.amount(),
                        purchase.expiresAt(),
                        purchase.renewal(),
                        now));
    }
}
