package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.CheckoutUseCase;
import com.apirat.shop.order.application.usecase.OrderLifecycleUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class BlockedSellerJob {

    private static final Logger log = LoggerFactory.getLogger(BlockedSellerJob.class);

    private final CheckoutUseCase checkouts;
    private final OrderLifecycleUseCase orders;

    public BlockedSellerJob(CheckoutUseCase checkouts, OrderLifecycleUseCase orders) {
        this.checkouts = checkouts;
        this.orders = orders;
    }

    @Scheduled(fixedDelayString = "${app.order.blocked-seller-poll-interval-ms:5000}")
    public void cancelOfBlockedSellers() {
        int unpaid = checkouts.cancelOfBlockedSellers();
        int refunded = orders.cancelOfBlockedSellers();
        if (unpaid + refunded > 0) {
            log.info("Blocked sellers: cancelled {} unpaid checkouts, refunded {} orders", unpaid, refunded);
        }
    }
}
