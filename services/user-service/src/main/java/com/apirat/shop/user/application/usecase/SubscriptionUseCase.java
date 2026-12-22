package com.apirat.shop.user.application.usecase;

import com.apirat.shop.contracts.events.PaymentDecidedEvent;
import com.apirat.shop.contracts.events.SubscriptionPurchaseChangedEvent;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import com.apirat.shop.user.application.port.SubscriptionRepository;
import com.apirat.shop.user.application.port.UserAccountRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.model.BillingPeriod;
import com.apirat.shop.user.domain.model.MembershipTier;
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
    private final UserAccountRepository users;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Settings settings;

    public SubscriptionUseCase(
            SubscriptionRepository subscriptions,
            UserAccountRepository users,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            Settings settings
    ) {
        this.subscriptions = subscriptions;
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
            List<Subscription.Offer> offers
    ) {
    }

    /** What the running term allows this month. */
    public record Membership(MembershipTier tier, int monthlyCouponQuota, QuotaMonth month) {
    }

    public Overview getOverview(UUID userId) {
        Instant now = Instant.now(clock);
        Subscription subscription = subscriptions.findSubscription(userId, now);
        List<SubscriptionPlan> plans = Arrays.stream(MembershipTier.values()).map(settings.plans()::get).toList();
        List<Subscription.Offer> offers = plans.stream()
                .flatMap(plan -> Arrays.stream(BillingPeriod.values())
                        .flatMap(period -> subscription.offer(plan, period, now, settings.zone()).stream()))
                .toList();
        return new Overview(
                subscription.current(now),
                subscription.next(now),
                subscriptions.findPendingPurchase(userId).filter(purchase -> purchase.isPayableAt(now)),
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
            Subscription.Offer offer = subscription.offer(settings.plans().get(tier), period, now, settings.zone())
                    .orElseThrow(() -> new BusinessConflictException(
                            "plan-unavailable", "This plan cannot be bought right now"));

            subscriptions.findPendingPurchase(user.id()).ifPresent(replaced -> {
                subscriptions.decidePurchase(replaced.id(), PurchaseStatus.CANCELLED, now);
                publish(user, replaced, SubscriptionPurchaseChangedEvent.Status.CANCELLED, now);
            });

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
                    now);
            subscriptions.insertPurchase(purchase);
            publish(user, purchase, SubscriptionPurchaseChangedEvent.Status.OPENED, now);
            return purchase;
        });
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
            users.findByIdForUpdate(purchase.userId()).orElseThrow();
            PurchaseStatus decision = event.succeeded() ? PurchaseStatus.PAID : PurchaseStatus.FAILED;
            if (subscriptions.decidePurchase(purchase.id(), decision, now) && event.succeeded()) {
                activate(purchase, now);
            }
            return null;
        });
    }

    private void activate(SubscriptionPurchase purchase, Instant now) {
        if (purchase.kind() == PurchaseKind.UPGRADE) {
            SubscriptionTerm term = subscriptions.findTerm(purchase.upgradedTermId()).orElseThrow();
            subscriptions.updateTerm(term.upgradedTo(purchase.tier(), purchase.fullPrice()), now);
            return;
        }
        Instant startsAt = subscriptions.findSubscription(purchase.userId(), now).nextStart(now);
        subscriptions.insertTerm(SubscriptionTerm.startingAt(startsAt, purchase.userId(), purchase.tier(),
                purchase.period(), purchase.fullPrice(), settings.zone()), now);
    }

    private void publish(
            UserAccount user,
            SubscriptionPurchase purchase,
            SubscriptionPurchaseChangedEvent.Status status,
            Instant now
    ) {
        outbox.append(SubscriptionPurchaseChangedEvent.TOPIC, "subscription-purchase", purchase.id().toString(), now,
                new SubscriptionPurchaseChangedEvent(purchase.id(), user.keycloakSub(), status, purchase.amount(),
                        purchase.expiresAt(), now));
    }
}
