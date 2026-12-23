package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.ReturnRestockedEvent;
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
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

public class ManageStockUseCase {

    /** From this many units on, sellers are warned. */
    private static final int LOW_STOCK = 5;
    /** As many as catalog-service names in one request. */
    private static final int MAX_WARNINGS = 100;

    private final StockRepository stock;
    private final ProductStockAnnouncer announcer;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageStockUseCase(
            StockRepository stock,
            ProductStockAnnouncer announcer,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.stock = stock;
        this.announcer = announcer;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onVariantCreated(UUID eventId, VariantCreatedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, VariantCreatedEvent.TOPIC, now)) {
                stock.open(event.variantId(), event.productId(), event.shopId(), event.sellerKeycloakSub(),
                        event.createdAt());
                if (event.openingStock() != null && event.openingStock() > 0) {
                    addUnits(Map.of(event.variantId(), event.openingStock()), now);
                }
            }
            return null;
        });
    }

    /** Units that a customer sent back and the seller found good enough to sell again. */
    public void onReturnRestocked(UUID eventId, ReturnRestockedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, ReturnRestockedEvent.TOPIC, now)) {
                Map<UUID, Integer> returned = event.items().stream().collect(Collectors.toMap(
                        ReturnRestockedEvent.Item::variantId, ReturnRestockedEvent.Item::quantity));
                addUnits(returned, now);
            }
            return null;
        });
    }

    private void addUnits(Map<UUID, Integer> units, Instant now) {
        List<StockItem> locked = stock.lockAll(units.keySet());
        stock.adjust(units, 1, 0, now);
        announcer.announceChanges(locked);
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

    /** Can contain deleted products; catalog-service knows which ones are still for sale. */
    public List<StockItem> listLowForSeller(String sellerKeycloakSub) {
        return stock.findLow(sellerKeycloakSub, LOW_STOCK, MAX_WARNINGS);
    }

    /** Sellable units per product. Products of other sellers are left out. */
    public Map<UUID, Integer> getTotalsForSeller(String sellerKeycloakSub, Collection<UUID> productIds) {
        return stock.sumAvailable(sellerKeycloakSub, productIds);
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
                        "stock-changed", "Stock changed to %d since it was loaded".formatted(current.onHand()));
            }
            if (onHand < current.reserved()) {
                throw new BusinessConflictException(
                        "stock-reserved", "%d units are reserved by open checkouts".formatted(current.reserved()));
            }
            stock.setOnHand(variantId, onHand, Instant.now(clock));
            announcer.announceChanges(List.of(current));
            return new StockItem(current.variantId(), current.productId(), onHand, current.reserved());
        });
    }
}
