package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/** Remembers which products are sold out, only to list them last. inventory-service decides what can be bought. */
public class ReplicateStockUseCase {

    private final ProductRepository products;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReplicateStockUseCase(
            ProductRepository products,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.products = products;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onProductStockChanged(UUID eventId, ProductStockChangedEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ProductStockChangedEvent.TOPIC, Instant.now(clock))) {
                products.setInStock(event.productId(), event.inStock(), event.changedAt());
            }
            return null;
        });
    }
}
