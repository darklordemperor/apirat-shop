package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.contracts.events.SaleUnitsClaimedEvent;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

/**
 * Remembers how many units of a limited sale are taken, to show what is left and the regular price afterwards.
 * order-service decides who gets one.
 */
public class ReplicateSaleClaimsUseCase {

    private final ProductRepository products;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReplicateSaleClaimsUseCase(
            ProductRepository products, ProcessedEvents processedEvents, TransactionRunner transactions, Clock clock) {
        this.products = products;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onSaleUnitsClaimed(UUID eventId, SaleUnitsClaimedEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, SaleUnitsClaimedEvent.TOPIC, Instant.now(clock))) {
                products.saveSaleClaims(event.productId(), event.saleStartsAt(), event.claimed(), event.revision());
            }
            return null;
        });
    }
}
