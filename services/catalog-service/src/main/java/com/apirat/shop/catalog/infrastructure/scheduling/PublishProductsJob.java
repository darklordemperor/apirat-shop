package com.apirat.shop.catalog.infrastructure.scheduling;

import com.apirat.shop.catalog.application.usecase.ManageSellerCatalogUseCase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Shows the products that sellers prepared for a certain time. */
@Component
public class PublishProductsJob {

    private static final Logger log = LoggerFactory.getLogger(PublishProductsJob.class);

    private final ManageSellerCatalogUseCase catalog;

    public PublishProductsJob(ManageSellerCatalogUseCase catalog) {
        this.catalog = catalog;
    }

    @Scheduled(fixedDelayString = "${app.publish.poll-interval-ms:15000}")
    public void publishDue() {
        int published = catalog.publishDue();
        if (published > 0) {
            log.info("{} products came on sale at their time", published);
        }
    }
}
