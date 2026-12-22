package com.apirat.shop.user.domain.model;

import java.math.BigDecimal;

public record SubscriptionPlan(
        MembershipTier tier,
        BigDecimal monthlyPrice,
        BigDecimal annualPrice,
        int monthlyCouponQuota
) {

    public BigDecimal price(BillingPeriod period) {
        return switch (period) {
            case MONTHLY -> monthlyPrice;
            case ANNUAL -> annualPrice;
        };
    }
}
