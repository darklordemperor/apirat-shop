package com.apirat.shop.order.domain.model;

import java.time.Instant;

/**
 * Paid membership of a customer as reported by user-service, with the month its coupon quota counts in.
 */
public record Membership(MemberTier tier, int monthlyQuota, Instant periodStart, Instant periodEnd) {
}
