package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.exception.BusinessConflictException;
import com.apirat.shop.inventory.domain.exception.ResourceNotFoundException;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public class ManageStockUseCase {

    private final StockRepository stock;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageStockUseCase(
            StockRepository stock,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.stock = stock;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onVariantCreated(UUID eventId, VariantCreatedEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, VariantCreatedEvent.TOPIC, Instant.now(clock))) {
                stock.open(event.variantId(), event.productId(), event.shopId(), event.sellerKeycloakSub(),
                        event.createdAt());
            }
            return null;
        });
    }

    public List<StockItem> getAvailability(Collection<UUID> variantIds) {
        return stock.findByIds(variantIds);
    }

    public List<UUID> getProductsInStock(Collection<UUID> productIds) {
        return stock.findProductsInStock(productIds);
    }

    public List<StockItem> listForSeller(String sellerKeycloakSub, UUID productId) {
        return stock.findOwnedByProduct(sellerKeycloakSub, productId);
    }

    /**
     * Sets the counted stock. {@code expectedOnHand} is what the seller saw, so a sale that happened
     * in between is not silently overwritten.
     */
    public StockItem setOnHand(String sellerKeycloakSub, UUID variantId, int onHand, int expectedOnHand) {
        return transactions.inTransaction(() -> {
            StockItem current = stock.lockOwned(sellerKeycloakSub, variantId)
                    .orElseThrow(() -> new ResourceNotFoundException("Stock item not found"));
            if (current.onHand() != expectedOnHand) {
                throw new BusinessConflictException(
                        "Stock changed to %d since it was loaded".formatted(current.onHand()));
            }
            if (onHand < current.reserved()) {
                throw new BusinessConflictException(
                        "%d units are reserved by open checkouts".formatted(current.reserved()));
            }
            stock.setOnHand(variantId, onHand, Instant.now(clock));
            return new StockItem(current.variantId(), current.productId(), onHand, current.reserved());
        });
    }
}
