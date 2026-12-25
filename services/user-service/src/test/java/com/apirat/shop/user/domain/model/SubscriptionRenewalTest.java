package com.apirat.shop.user.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.apirat.shop.user.domain.model.SubscriptionRenewal.Notice;
import com.apirat.shop.user.domain.model.SubscriptionRenewal.Step;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SubscriptionRenewalTest {

    private static final Instant END = Instant.parse("2027-02-01T00:00:00Z");
    private static final SubscriptionPlan SILVER =
            new SubscriptionPlan(MembershipTier.SILVER, new BigDecimal("129"), new BigDecimal("1290"), 4);

    private final SubscriptionTerm term = new SubscriptionTerm(
            UUID.randomUUID(),
            UUID.randomUUID(),
            MembershipTier.SILVER,
            BillingPeriod.MONTHLY,
            new BigDecimal("99"),
            END.minus(Duration.ofDays(31)),
            END);
    private final SubscriptionRenewal untold = new SubscriptionRenewal(term.userId(), null, true);

    @Test
    void theCustomerIsToldAWeekBeforeTheEndAndChargedThreeDaysBeforeIt() {
        Instant week = END.minus(Duration.ofDays(7));
        assertThat(untold.stepAt(term, week.minusMillis(1))).isEqualTo(Step.WAIT);
        assertThat(untold.stepAt(term, week)).isEqualTo(Step.TELL);

        Notice notice = SubscriptionRenewal.noticeAt(term, SILVER, week);
        assertThat(notice)
                .isEqualTo(new Notice(
                        term.id(),
                        MembershipTier.SILVER,
                        BillingPeriod.MONTHLY,
                        new BigDecimal("129"),
                        END.minus(Duration.ofDays(3))));
        SubscriptionRenewal told = untold.told(notice);
        assertThat(told.userId()).isEqualTo(term.userId());
        assertThat(told.failed()).as("since it was told").isFalse();
        assertThat(told.stepAt(term, notice.nextAttemptAt().minusMillis(1))).isEqualTo(Step.WAIT);
        assertThat(told.stepAt(term, notice.nextAttemptAt())).isEqualTo(Step.CHARGE);
    }

    @Test
    void whoeverIsToldLateStillHasADay() {
        Instant late = END.minus(Duration.ofHours(5));
        assertThat(SubscriptionRenewal.noticeAt(term, SILVER, late).nextAttemptAt())
                .isEqualTo(late.plus(Duration.ofDays(1)));
    }

    @Test
    void anUpgradeOrAnotherTermHasToBeToldAgain() {
        SubscriptionRenewal told = untold.told(SubscriptionRenewal.noticeAt(term, SILVER, END));
        assertThat(told.hasToldAbout(term)).isTrue();
        assertThat(untold.hasToldAbout(term)).isFalse();
        SubscriptionTerm upgraded = term.upgradedTo(MembershipTier.GOLD, new BigDecimal("249"));
        assertThat(told.hasToldAbout(upgraded)).isFalse();
        assertThat(told.stepAt(upgraded, END)).isEqualTo(Step.TELL);
        assertThat(told.hasToldAbout(new SubscriptionTerm(
                        UUID.randomUUID(),
                        term.userId(),
                        term.tier(),
                        term.period(),
                        term.fullPrice(),
                        term.startsAt(),
                        term.endsAt())))
                .isFalse();
    }

    @Test
    void aFailedChargeIsTriedAgainEveryDayUntilTwoDaysAfterTheEnd() {
        SubscriptionRenewal failed = new SubscriptionRenewal(
                term.userId(), SubscriptionRenewal.noticeAt(term, SILVER, END.minus(Duration.ofDays(7))), true);
        SubscriptionRenewal charged = failed.chargedAt(END);
        assertThat(charged.failed()).isTrue();
        assertThat(charged.userId()).isEqualTo(term.userId());
        assertThat(charged.notice())
                .isEqualTo(new Notice(
                        term.id(),
                        MembershipTier.SILVER,
                        BillingPeriod.MONTHLY,
                        new BigDecimal("129"),
                        END.plus(Duration.ofDays(1))));
        Instant last = END.plus(Duration.ofDays(2));
        assertThat(charged.stepAt(term, last)).isEqualTo(Step.CHARGE);
        assertThat(charged.stepAt(term, last.plusMillis(1))).isEqualTo(Step.GIVE_UP);
    }
}
