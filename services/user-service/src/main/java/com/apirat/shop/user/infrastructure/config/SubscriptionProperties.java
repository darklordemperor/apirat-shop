package com.apirat.shop.user.infrastructure.config;

import com.apirat.shop.user.application.usecase.SubscriptionUseCase.Settings;
import com.apirat.shop.user.domain.model.MembershipTier;
import com.apirat.shop.user.domain.model.SubscriptionPlan;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.subscription")
public record SubscriptionProperties(ZoneId zone, Duration paymentWindow, Map<MembershipTier, Plan> plans) {

    public record Plan(BigDecimal monthlyPrice, BigDecimal annualPrice, int monthlyCouponQuota) {
    }

    Settings toSettings() {
        Map<MembershipTier, SubscriptionPlan> byTier = new EnumMap<>(MembershipTier.class);
        plans.forEach((tier, plan) -> byTier.put(tier, new SubscriptionPlan(
                tier, plan.monthlyPrice(), plan.annualPrice(), plan.monthlyCouponQuota())));
        return new Settings(byTier, paymentWindow, zone);
    }
}
