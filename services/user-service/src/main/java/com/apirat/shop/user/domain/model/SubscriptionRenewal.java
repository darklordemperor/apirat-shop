package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A membership that goes on by itself with the plan of the last paid term, until the customer switches that off.
 * {@code notice} is null until the customer was told about the next charge, and {@code failed} says whether the wallet
 * did not hold enough money since then.
 */
public record SubscriptionRenewal(UUID userId, Notice notice, boolean failed) {

    private static final Duration NOTICE_BEFORE_END = Duration.ofDays(7);
    private static final Duration CHARGE_BEFORE_END = Duration.ofDays(3);
    private static final Duration NOTICE_TIME = Duration.ofDays(1);
    private static final Duration RETRY_AFTER = Duration.ofDays(1);
    private static final Duration GIVE_UP_AFTER_END = Duration.ofDays(2);

    public enum Step {
        WAIT,
        TELL,
        CHARGE,
        GIVE_UP
    }

    /** What the customer was told. Only this is charged, also when the price of the plan has changed since. */
    public record Notice(
            UUID termId, MembershipTier tier, BillingPeriod period, BigDecimal price, Instant nextAttemptAt) {}

    /** {@code last} is the last paid term, also when it is over. */
    public Step stepAt(SubscriptionTerm last, Instant now) {
        if (now.isAfter(last.endsAt().plus(GIVE_UP_AFTER_END))) {
            return Step.GIVE_UP;
        }
        if (!hasToldAbout(last)) {
            return now.isBefore(last.endsAt().minus(NOTICE_BEFORE_END)) ? Step.WAIT : Step.TELL;
        }
        return now.isBefore(notice.nextAttemptAt()) ? Step.WAIT : Step.CHARGE;
    }

    /** Another term or an upgrade since then costs something else, so the customer has to be told again. */
    public boolean hasToldAbout(SubscriptionTerm last) {
        return notice != null && notice.termId().equals(last.id()) && notice.tier() == last.tier();
    }

    /** What the customer has to be told now. */
    public static Notice noticeAt(SubscriptionTerm last, SubscriptionPlan plan, Instant now) {
        Instant earliest = now.plus(NOTICE_TIME);
        Instant usual = last.endsAt().minus(CHARGE_BEFORE_END);
        return new Notice(
                last.id(),
                last.tier(),
                last.period(),
                plan.price(last.period()),
                earliest.isAfter(usual) ? earliest : usual);
    }

    public SubscriptionRenewal told(Notice told) {
        return new SubscriptionRenewal(userId, told, false);
    }

    /** Whatever comes out of this charge, there is not another one before that. */
    public SubscriptionRenewal chargedAt(Instant now) {
        return triedAgainAt(now.plus(RETRY_AFTER));
    }

    public SubscriptionRenewal triedAgainAt(Instant nextAttemptAt) {
        return new SubscriptionRenewal(
                userId,
                new Notice(notice.termId(), notice.tier(), notice.period(), notice.price(), nextAttemptAt),
                failed);
    }
}
