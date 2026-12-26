package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.contracts.events.ProductNewsEvent.Kind;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.StockLowEvent;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Remembers which products and variants are sold out, to list them last and to tell who waits for them. inventory-service decides
 * what can be bought.
 */
public class ReplicateStockUseCase {

    private final ProductRepository products;
    private final ProductNews news;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReplicateStockUseCase(
            ProductRepository products,
            ProductNews news,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        this.products = products;
        this.news = news;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** inventory-service does not know what a product is called. */
    public void onStockLow(UUID eventId, StockLowEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, StockLowEvent.TOPIC, now)) {
                news.tellSeller(event.productId(), Kind.LOW_STOCK, now);
            }
            return null;
        });
    }

    public void onProductStockChanged(UUID eventId, ProductStockChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, ProductStockChangedEvent.TOPIC, now)
                    && products.setInStock(
                            event.productId(), event.inStock(), event.availableVariantIds(), event.changedAt())) {
                news.tellWishlists(event.productId(), Kind.BACK_IN_STOCK, now);
            }
            return null;
        });
    }
}
