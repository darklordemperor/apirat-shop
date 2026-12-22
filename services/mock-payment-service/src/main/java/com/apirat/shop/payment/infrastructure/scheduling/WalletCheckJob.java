package com.apirat.shop.payment.infrastructure.scheduling;

import com.apirat.shop.payment.application.port.WalletRepository;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicInteger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Compares every balance with its ledger. Not on each metrics scrape, because it reads all entries. */
@Component
public class WalletCheckJob {

    private static final Logger log = LoggerFactory.getLogger(WalletCheckJob.class);

    private final WalletRepository wallets;
    private final AtomicInteger mismatches;

    public WalletCheckJob(WalletRepository wallets, MeterRegistry registry) {
        this.wallets = wallets;
        this.mismatches = registry.gauge("apirat.wallets.mismatched", new AtomicInteger());
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "${app.wallet.check-interval:PT1H}")
    public void compareBalancesWithLedger() {
        mismatches.set(wallets.countMismatches());
        if (mismatches.get() > 0) {
            log.error("{} wallets have a balance that is not the sum of their entries", mismatches.get());
        }
    }
}
