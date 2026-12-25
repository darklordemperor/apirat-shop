package com.apirat.shop.user.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.apirat.shop.user.domain.model.Subscription.Offer;
import com.apirat.shop.user.domain.model.SubscriptionTerm.QuotaMonth;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SubscriptionTest {

    private static final ZoneId BANGKOK = ZoneId.of("Asia/Bangkok");
    private static final Instant START = Instant.parse("2027-01-01T00:00:00Z");
    private static final Instant HALFWAY = Instant.parse("2027-01-16T12:00:00Z");
    private static final SubscriptionPlan BRONZE = plan(MembershipTier.BRONZE, "59", "590");
    private static final SubscriptionPlan SILVER = plan(MembershipTier.SILVER, "129", "1290");
    private static final SubscriptionPlan GOLD = plan(MembershipTier.GOLD, "249", "2490");

    @Test
    void aTermLastsOneCalendarMonthOrYearInTheShopTimeZone() {
        // 31 January 00:30 in Bangkok, still 30 January in UTC
        Instant endOfJanuary = Instant.parse("2027-01-30T17:30:00Z");
        assertThat(term(MembershipTier.BRONZE, BillingPeriod.MONTHLY, endOfJanuary)
                        .endsAt())
                .isEqualTo(Instant.parse("2027-02-27T17:30:00Z"));
        assertThat(term(MembershipTier.BRONZE, BillingPeriod.ANNUAL, endOfJanuary)
                        .endsAt())
                .isEqualTo(Instant.parse("2028-01-30T17:30:00Z"));
    }

    @Test
    void quotaMonthsFollowTheStartOfTheTermWithoutDrifting() {
        SubscriptionTerm term = term(MembershipTier.GOLD, BillingPeriod.ANNUAL, Instant.parse("2027-01-30T17:30:00Z"));
        Instant february = Instant.parse("2027-02-27T17:30:00Z");
        Instant march = Instant.parse("2027-03-30T17:30:00Z");
        assertThat(term.quotaMonthAt(february.minusMillis(1), BANGKOK))
                .isEqualTo(new QuotaMonth(term.startsAt(), february));
        assertThat(term.quotaMonthAt(february, BANGKOK)).isEqualTo(new QuotaMonth(february, march));
        assertThat(term.quotaMonthAt(term.endsAt().minusMillis(1), BANGKOK).endsAt())
                .isEqualTo(term.endsAt());
    }

    @Test
    void withoutAMembershipEveryPlanStartsNowAtFullPrice() {
        Offer offer = offer(new Subscription(List.of()), SILVER, BillingPeriod.ANNUAL, START)
                .orElseThrow();
        assertThat(offer.kind()).isEqualTo(PurchaseKind.START);
        assertThat(offer.amount()).isEqualByComparingTo("1290");
        assertThat(offer.startsAt()).isEqualTo(START);
    }

    @Test
    void upgradeCostsTheDifferenceForTheTimeLeft() {
        SubscriptionTerm running = term(MembershipTier.BRONZE, BillingPeriod.MONTHLY, START);
        Subscription subscription = new Subscription(List.of(running));

        Offer upgrade =
                offer(subscription, GOLD, BillingPeriod.MONTHLY, HALFWAY).orElseThrow();
        assertThat(upgrade.kind()).isEqualTo(PurchaseKind.UPGRADE);
        assertThat(upgrade.amount()).isEqualByComparingTo("95.00"); // (249 - 59) / 2
        assertThat(upgrade.endsAt()).isEqualTo(running.endsAt());
        assertThat(offer(subscription, GOLD, BillingPeriod.ANNUAL, HALFWAY)).isEmpty();

        // The next upgrade counts from the new tier, and a cheaper new price never pays money out
        SubscriptionTerm silver = running.upgradedTo(MembershipTier.SILVER, new BigDecimal("129"));
        assertThat(silver.upgradePrice(new BigDecimal("249"), HALFWAY)).isEqualByComparingTo("60.00");
        assertThat(silver.upgradePrice(new BigDecimal("100"), HALFWAY)).isEqualByComparingTo("0");
    }

    @Test
    void sameOrLowerTierIsPaidInAdvanceForTheNextTermOnce() {
        SubscriptionTerm running = term(MembershipTier.SILVER, BillingPeriod.MONTHLY, START);
        Subscription subscription = new Subscription(List.of(running));
        for (SubscriptionPlan plan : List.of(BRONZE, SILVER)) {
            Offer next =
                    offer(subscription, plan, BillingPeriod.ANNUAL, HALFWAY).orElseThrow();
            assertThat(next.kind()).isEqualTo(PurchaseKind.NEXT_TERM);
            assertThat(next.amount()).isEqualByComparingTo(plan.annualPrice());
            assertThat(next.startsAt()).isEqualTo(running.endsAt());
        }

        Subscription paidAhead = new Subscription(
                List.of(running, term(MembershipTier.BRONZE, BillingPeriod.MONTHLY, running.endsAt())));
        assertThat(offer(paidAhead, BRONZE, BillingPeriod.MONTHLY, HALFWAY)).isEmpty();
        assertThat(offer(paidAhead, GOLD, BillingPeriod.MONTHLY, HALFWAY)).isPresent();
        assertThat(paidAhead.current(running.endsAt()).orElseThrow().tier()).isEqualTo(MembershipTier.BRONZE);
        assertThat(paidAhead.next(running.endsAt())).isEmpty();
    }

    @Test
    void aTermPaidLateStartsWhenItIsPaid() {
        SubscriptionTerm ended = term(MembershipTier.SILVER, BillingPeriod.MONTHLY, START);
        Instant late = ended.endsAt().plusSeconds(60);
        assertThat(new Subscription(List.of(ended)).nextStart(late)).isEqualTo(late);
        assertThat(new Subscription(List.of(ended)).nextStart(HALFWAY)).isEqualTo(ended.endsAt());
    }

    @Test
    void aPurchaseIsPaidOnceAndInTime() {
        assertThat(purchase(PurchaseStatus.PENDING_PAYMENT).isPayableAt(HALFWAY.minusMillis(1)))
                .isTrue();
        assertThat(purchase(PurchaseStatus.PENDING_PAYMENT).isPayableAt(HALFWAY))
                .isFalse();
        assertThat(purchase(PurchaseStatus.PAID).isPayableAt(START)).isFalse();
    }

    private static SubscriptionPurchase purchase(PurchaseStatus status) {
        return new SubscriptionPurchase(
                UUID.randomUUID(),
                UUID.randomUUID(),
                PurchaseKind.START,
                MembershipTier.BRONZE,
                BillingPeriod.MONTHLY,
                BigDecimal.TEN,
                BigDecimal.TEN,
                null,
                status,
                HALFWAY,
                START,
                false);
    }

    private static Optional<Offer> offer(
            Subscription subscription, SubscriptionPlan plan, BillingPeriod period, Instant now) {
        return subscription.offer(plan, period, now, BANGKOK);
    }

    private static SubscriptionTerm term(MembershipTier tier, BillingPeriod period, Instant startsAt) {
        SubscriptionPlan plan = List.of(BRONZE, SILVER, GOLD).get(tier.ordinal());
        return SubscriptionTerm.startingAt(startsAt, UUID.randomUUID(), tier, period, plan.price(period), BANGKOK);
    }

    private static SubscriptionPlan plan(MembershipTier tier, String monthly, String annual) {
        return new SubscriptionPlan(tier, new BigDecimal(monthly), new BigDecimal(annual), 2);
    }
}
