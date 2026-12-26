package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.contracts.events.VariantCreatedEvent;
import com.apirat.shop.inventory.application.port.StockHistory;
import com.apirat.shop.inventory.application.port.StockHistory.MovementPage;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.exception.BusinessConflictException;
import com.apirat.shop.inventory.domain.exception.ResourceNotFoundException;
import com.apirat.shop.inventory.domain.model.MovementReason;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

public class ManageStockUseCase {

    /** As many as catalog-service names in one request. */
    private static final int MAX_WARNINGS = 100;

    private final StockRepository stock;
    private final StockHistory history;
    private final StockMover mover;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageStockUseCase(
            StockRepository stock,
            StockHistory history,
            StockMover mover,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock) {
        this.stock = stock;
        this.history = history;
        this.mover = mover;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
    }

    /** The person who changes something: the seller or somebody of the staff. */
    public record Actor(String keycloakSub, String name) {}

    public void onVariantCreated(UUID eventId, VariantCreatedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, VariantCreatedEvent.TOPIC, now)) {
                stock.open(
                        event.variantId(),
                        event.productId(),
                        event.shopId(),
                        event.sellerKeycloakSub(),
                        event.createdAt());
                if (event.openingStock() != null && event.openingStock() > 0) {
                    mover.add(Map.of(event.variantId(), event.openingStock()), MovementReason.OPENED, Map.of(), now);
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
                Map<UUID, Integer> returned = event.items().stream()
                        .collect(Collectors.toMap(
                                ReturnRestockedEvent.Item::variantId, ReturnRestockedEvent.Item::quantity));
                mover.add(returned, MovementReason.RETURNED, ordersOf(returned.keySet(), event.orderId()), now);
            }
            return null;
        });
    }

    static Map<UUID, UUID> ordersOf(Collection<UUID> variantIds, UUID orderId) {
        return variantIds.stream().collect(Collectors.toMap(Function.identity(), variantId -> orderId));
    }

    public MovementPage listHistory(String sellerKeycloakSub, UUID productId, int page, int size) {
        return history.findByProduct(sellerKeycloakSub, productId, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public List<StockItem> getAvailability(Collection<UUID> variantIds) {
        return stock.findByIds(variantIds);
    }

    public List<UUID> getProductsInStock(Collection<UUID> productIds) {
        return stock.findProductsInStock(productIds);
    }

    public List<StockItem> listForSeller(String sellerKeycloakSub, Collection<UUID> productIds) {
        return stock.findOwnedByProducts(sellerKeycloakSub, productIds);
    }

    /** Can contain deleted products; catalog-service knows which ones are still for sale. */
    public List<StockItem> listLowForSeller(String sellerKeycloakSub) {
        return stock.findLow(sellerKeycloakSub, MAX_WARNINGS);
    }

    /** From how many units on the seller is warned; empty for never. */
    public Optional<Integer> getLowAt(String sellerKeycloakSub, UUID productId) {
        if (stock.findOwnedByProducts(sellerKeycloakSub, List.of(productId)).isEmpty()) {
            throw new ResourceNotFoundException("Product not found");
        }
        return Optional.ofNullable(stock.findLowAt(List.of(productId)).get(productId));
    }

    /** {@code units} is null for never, and 0 for only when it is sold out. */
    public void setLowAt(String sellerKeycloakSub, UUID productId, Integer units) {
        if (!stock.setLowAt(sellerKeycloakSub, productId, units)) {
            throw new ResourceNotFoundException("Product not found");
        }
    }

    /** Sellable units per product. Products of other sellers are left out. */
    public Map<UUID, Integer> getTotalsForSeller(String sellerKeycloakSub, Collection<UUID> productIds) {
        return stock.sumAvailable(sellerKeycloakSub, productIds);
    }

    /**
     * Sets the counted stock. {@code expectedOnHand} is what the seller saw, so a sale that happened
     * in between is not silently overwritten.
     */
    public StockItem setOnHand(String sellerKeycloakSub, Actor actor, UUID variantId, int onHand, int expectedOnHand) {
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
            mover.count(current, onHand, actor.keycloakSub(), actor.name(), Instant.now(clock));
            return new StockItem(current.variantId(), current.productId(), onHand, current.reserved());
        });
    }
}
