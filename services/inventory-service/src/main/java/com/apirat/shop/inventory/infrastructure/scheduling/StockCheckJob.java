package com.apirat.shop.inventory.infrastructure.scheduling;

import com.apirat.shop.inventory.application.port.StockBooks;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Compares every stock with its reservations and its history. Not on each metrics scrape, because it reads them all. */
@Component
public class StockCheckJob {

    private static final Logger log = LoggerFactory.getLogger(StockCheckJob.class);

    private final StockBooks books;
    private final AtomicInteger mismatches;

    public StockCheckJob(StockBooks books, MeterRegistry registry) {
        this.books = books;
        this.mismatches = registry.gauge("apirat.stock.mismatched", new AtomicInteger());
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "${app.stock.check-interval:PT1H}")
    public void compareStock() {
        mismatches.set(books.countMismatches());
        if (mismatches.get() > 0) {
            log.error(
                    "{} variants have a stock that does not fit their reservations or their history", mismatches.get());
        }
    }
}
