package com.apirat.shop.user.infrastructure.scheduling;

import com.apirat.shop.user.application.usecase.RenewSubscriptionUseCase;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Several instances may run it: each customer is handled under a lock. */
@Component
public class SubscriptionRenewalJob {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionRenewalJob.class);

    private final RenewSubscriptionUseCase renewals;

    public SubscriptionRenewalJob(RenewSubscriptionUseCase renewals) {
        this.renewals = renewals;
    }

    @Scheduled(
            initialDelayString = "${app.subscription.renewal-interval:5m}",
            fixedDelayString = "${app.subscription.renewal-interval:5m}")
    public void renew() {
        for (UUID userId : renewals.findDue()) {
            try {
                renewals.renew(userId);
            } catch (RuntimeException ex) {
                log.error("Could not renew the membership of user {}", userId, ex);
            }
        }
    }
}
