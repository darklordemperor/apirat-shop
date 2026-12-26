package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.CollectCouponsUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Reminds customers of collected coupons that expire within a day. */
@Component
public class CouponReminderJob {

    private static final Logger log = LoggerFactory.getLogger(CouponReminderJob.class);

    private final CollectCouponsUseCase coupons;

    public CouponReminderJob(CollectCouponsUseCase coupons) {
        this.coupons = coupons;
    }

    @Scheduled(fixedDelayString = "${app.order.coupon-reminder-interval-ms:60000}")
    public void remind() {
        int reminded = coupons.remindOfExpiring();
        if (reminded > 0) {
            log.info("{} customers were reminded of a coupon that expires soon", reminded);
        }
    }
}
