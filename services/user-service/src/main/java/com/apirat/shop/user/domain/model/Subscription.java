package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * The running term of a user and at most one paid term after it.
 */
public record Subscription(List<SubscriptionTerm> terms) {

    /** What a customer can buy right now. */
    public record Offer(
            PurchaseKind kind,
            MembershipTier tier,
            BillingPeriod period,
            BigDecimal amount,
            BigDecimal fullPrice,
            Instant startsAt,
            Instant endsAt) {}

    public Optional<SubscriptionTerm> current(Instant now) {
        return terms.stream().filter(term -> term.isRunningAt(now)).findFirst();
    }

    public Optional<SubscriptionTerm> next(Instant now) {
        return terms.stream().filter(term -> now.isBefore(term.startsAt())).findFirst();
    }

    /**
     * Empty when it cannot be bought: an upgrade keeps the billing period of the running term, and only one
     * term can be paid in advance.
     */
    public Optional<Offer> offer(SubscriptionPlan plan, BillingPeriod period, Instant now, ZoneId zone) {
        Optional<SubscriptionTerm> current = current(now);
        BigDecimal fullPrice = plan.price(period);
        if (current.isPresent() && plan.tier().compareTo(current.get().tier()) > 0) {
            SubscriptionTerm term = current.get();
            return term.period() != period
                    ? Optional.empty()
                    : Optional.of(new Offer(
                            PurchaseKind.UPGRADE,
                            plan.tier(),
                            period,
                            term.upgradePrice(fullPrice, now),
                            fullPrice,
                            now,
                            term.endsAt()));
        }
        if (next(now).isPresent()) {
            return Optional.empty();
        }
        SubscriptionTerm term = SubscriptionTerm.startingAt(
                current.map(SubscriptionTerm::endsAt).orElse(now), null, plan.tier(), period, fullPrice, zone);
        return Optional.of(new Offer(
                current.isPresent() ? PurchaseKind.NEXT_TERM : PurchaseKind.START,
                plan.tier(),
                period,
                fullPrice,
                fullPrice,
                term.startsAt(),
                term.endsAt()));
    }

    /** Right after the last paid term, or now when there is none left. */
    public Instant nextStart(Instant now) {
        return terms.stream()
                .map(SubscriptionTerm::endsAt)
                .max(Instant::compareTo)
                .filter(now::isBefore)
                .orElse(now);
    }
}
