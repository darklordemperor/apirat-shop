package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.ProductStockChangedEvent;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;

/** Tells other services when a variant sells out or is back. Runs inside the transaction that changed the stock. */
public class ProductStockAnnouncer {

    private final StockRepository stock;
    private final EventOutbox outbox;
    private final Clock clock;

    public ProductStockAnnouncer(StockRepository stock, EventOutbox outbox, Clock clock) {
        this.stock = stock;
        this.outbox = outbox;
        this.clock = clock;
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
