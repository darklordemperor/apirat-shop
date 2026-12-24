package com.apirat.shop.order.infrastructure.scheduling;

import com.apirat.shop.order.application.usecase.SellerSalesUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SalesCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(SalesCleanupJob.class);

    private final SellerSalesUseCase sales;

    public SalesCleanupJob(SellerSalesUseCase sales) {
        this.sales = sales;
    }

    @Scheduled(cron = "0 0 4 * * *", zone = "Asia/Bangkok")
    public void forgetOldAdditions() {
        log.info("Deleted {} old entries about additions to carts", sales.forgetOldAdditions());
    }
}
