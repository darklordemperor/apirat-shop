package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PaymentExpiryJob {

    private static final Logger log = LoggerFactory.getLogger(PaymentExpiryJob.class);

    private final CheckoutUseCase checkouts;

    public PaymentExpiryJob(CheckoutUseCase checkouts) {
        this.checkouts = checkouts;
    }

    @Scheduled(fixedDelayString = "${app.checkout.expiry-poll-interval-ms:15000}")
    public void cancelExpired() {
        int cancelled = checkouts.cancelExpired();
        if (cancelled > 0) {
            log.info("Processed {} checkouts past their stock or payment deadline", cancelled);
        }
    }
}
