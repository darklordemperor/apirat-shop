package com.apirat.shop.catalog.infrastructure.scheduling;

import com.apirat.shop.catalog.application.port.ProductRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Lists sort and filter by a stored price, which changes when a sale starts or ends. Prices that customers see or pay
 * do not wait for this job.
 */
@Component
public class SalePriceJob {

    private static final Logger log = LoggerFactory.getLogger(SalePriceJob.class);

    private final ProductRepository products;

    public SalePriceJob(ProductRepository products) {
        this.products = products;
    }

    @Scheduled(fixedDelayString = "${app.sale.poll-interval-ms:15000}")
    public void applyStartedAndEndedSales() {
        int changed = products.applyStartedAndEndedSales();
        if (changed > 0) {
            log.info("Sales started or ended for {} products", changed);
        }
    }
}
