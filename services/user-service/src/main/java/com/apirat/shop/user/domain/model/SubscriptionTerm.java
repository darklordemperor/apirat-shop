package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

/**
 * Paid membership time from {@code startsAt} up to, but not including, {@code endsAt}.
 */
public record SubscriptionTerm(
        UUID id,
        UUID userId,
        MembershipTier tier,
        BillingPeriod period,
        BigDecimal fullPrice,
        Instant startsAt,
        Instant endsAt) {

    private static final int MONEY_SCALE = 2;

    /** One month of the term. Coupons not used in it are lost. */
    public record QuotaMonth(Instant startsAt, Instant endsAt) {}

    /** {@code zone} decides what a calendar month is: 31 January plus one month ends on 28 February there. */
    public static SubscriptionTerm startingAt(
            Instant startsAt,
            UUID userId,
            MembershipTier tier,
            BillingPeriod period,
            BigDecimal fullPrice,
            ZoneId zone) {
        return new SubscriptionTerm(
                UUID.randomUUID(),
                userId,
                tier,
                period,
                fullPrice,
                startsAt,
                plusMonths(startsAt, period.months(), zone));
    }

    public boolean isRunningAt(Instant now) {
        return !now.isBefore(startsAt) && now.isBefore(endsAt);
    }

    /** The price difference for the part of the term that is left. */
    public BigDecimal upgradePrice(BigDecimal newFullPrice, Instant now) {
        BigDecimal left = BigDecimal.valueOf(Duration.between(now, endsAt).toMillis());
        BigDecimal whole = BigDecimal.valueOf(Duration.between(startsAt, endsAt).toMillis());
        return newFullPrice
                .subtract(fullPrice)
                .max(BigDecimal.ZERO)
                .multiply(left)
                .divide(whole, MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public SubscriptionTerm upgradedTo(MembershipTier newTier, BigDecimal newFullPrice) {
        return new SubscriptionTerm(id, userId, newTier, period, newFullPrice, startsAt, endsAt);
    }

    /**
     * Months are counted from the start of the term, not from the previous month, so a term that started on
     * the 31st does not drift to the 28th. An upgrade stays in the same month.
     */
    public QuotaMonth quotaMonthAt(Instant now, ZoneId zone) {
        int month = 1;
        while (month < period.months() && !now.isBefore(plusMonths(startsAt, month, zone))) {
            month++;
        }
        return new QuotaMonth(plusMonths(startsAt, month - 1, zone), plusMonths(startsAt, month, zone));
    }

    private static Instant plusMonths(Instant instant, int months, ZoneId zone) {
        return instant.atZone(zone).plusMonths(months).toInstant();
    }
}
