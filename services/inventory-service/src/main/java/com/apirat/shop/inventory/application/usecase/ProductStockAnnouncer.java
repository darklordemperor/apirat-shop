package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.contracts.events.StockLowEvent;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Tells other services when a variant sells out or is back. Runs inside the transaction that changed the stock. */
public class ProductStockAnnouncer {

    /** Units can come back and be sold again all day; nobody wants to read that every time. */
    private static final Duration PAUSE = Duration.ofDays(1);

    private final StockRepository stock;
    private final EventOutbox outbox;
    private final Clock clock;

    public ProductStockAnnouncer(StockRepository stock, EventOutbox outbox, Clock clock) {
        this.stock = stock;
        this.outbox = outbox;
        this.clock = clock;
    }

    /**
     * Warns the seller when customers just reserved so much that few units are left. {@code before} is the stock without
     * {@code reserved}. Call it after {@link #announceChanges}, which locks the products.
     */
    void warnOfLowStock(Collection<StockItem> before, Map<UUID, Integer> reserved, Instant now) {
        Map<UUID, Integer> lowAt = stock.findLowAt(
                before.stream().map(StockItem::productId).distinct().toList());
        before.stream()
                .filter(item -> {
                    Integer limit = lowAt.get(item.productId());
                    return limit != null
                            && item.available() > limit
                            && item.available() - reserved.get(item.variantId()) <= limit;
                })
                .map(StockItem::productId)
                .distinct()
                .sorted()
                .filter(productId -> stock.claimLowNews(productId, now, now.minus(PAUSE)))
                .forEach(productId -> outbox.append(
                        StockLowEvent.TOPIC, "product", productId.toString(), now, new StockLowEvent(productId, now)));
    }

    void announceChanges(Collection<StockItem> changed) {
        // A fixed order, because each product stays locked until the transaction ends
        changed.stream()
                .map(StockItem::productId)
                .distinct()
                .sorted()
                .forEach(productId -> stock.refreshProductState(productId).ifPresent(available -> {
                    // Read after the lock was taken, so the events of one product are in the right order
                    Instant now = Instant.now(clock);
                    outbox.append(
                            ProductStockChangedEvent.TOPIC,
                            "product",
                            productId.toString(),
                            now,
                            new ProductStockChangedEvent(productId, !available.isEmpty(), available, now));
                }));
    }
}
