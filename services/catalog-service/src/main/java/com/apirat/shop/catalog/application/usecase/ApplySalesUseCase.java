package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductRepository.PriceChange;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/** Brings the prices in lists up to date when a sale starts or ends, and tells who waits for a lower price or
 * follows the shop. */
public class ApplySalesUseCase {

    private final ProductRepository products;
    private final ProductNews news;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ApplySalesUseCase(
            ProductRepository products, ProductNews news, TransactionRunner transactions, Clock clock) {
        this.products = products;
        this.news = news;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** Returns for how many products. */
    public int applyStartedAndEndedSales() {
        return transactions.inTransaction(() -> {
            List<PriceChange> changes = products.applyStartedAndEndedSales();
            Instant now = Instant.now(clock);
            changes.stream()
                    .filter(PriceChange::cheaper)
                    .forEach(change -> {
                        news.tellWishlists(change.productId(), Kind.PRICE_DROPPED, now);
                        news.tellOfFlashSale(change.productId(), now);
                    });
            return changes.size();
        });
    }
}
