package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.inventory.application.port.StockHistory;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.model.MovementReason;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.inventory.domain.model.StockMovement;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Changes the units on hand, always together with the history and the news about it. Runs in the caller's transaction. */
public class StockMover {

    private final StockRepository stock;
    private final StockHistory history;
    private final ProductStockAnnouncer announcer;

    public StockMover(StockRepository stock, StockHistory history, ProductStockAnnouncer announcer) {
        this.stock = stock;
        this.history = history;
        this.announcer = announcer;
    }

    /** {@code orders} says which order each variant belongs to, as far as that is known. */
    void add(Map<UUID, Integer> units, MovementReason reason, Map<UUID, UUID> orders, Instant now) {
        move(units, 1, 0, reason, orders, now);
    }

    /** Takes units out that were reserved before. */
    void takeReserved(Map<UUID, Integer> units, Map<UUID, UUID> orders, Instant now) {
        move(units, -1, -1, MovementReason.SOLD, orders, now);
    }

    /** {@code current} is locked. */
    void count(StockItem current, int onHand, String actorSub, String actorName, Instant now) {
        stock.setOnHand(current.variantId(), onHand, now);
        if (onHand != current.onHand()) {
            history.add(
                    new StockMovement(
                            current.variantId(),
                            MovementReason.COUNTED,
                            onHand - current.onHand(),
                            onHand,
                            null,
                            actorName,
                            now),
                    actorSub);
        }
        announcer.announceChanges(List.of(current));
    }

    private void move(
            Map<UUID, Integer> units,
            int onHandSign,
            int reservedSign,
            MovementReason reason,
            Map<UUID, UUID> orders,
            Instant now) {
        List<StockItem> locked = stock.lockAll(units.keySet());
        stock.adjust(units, onHandSign, reservedSign, now);
        for (StockItem item : locked) {
            int change = onHandSign * units.get(item.variantId());
            history.add(
                    new StockMovement(
                            item.variantId(),
                            reason,
                            change,
                            item.onHand() + change,
                            orders.get(item.variantId()),
                            null,
                            now),
                    null);
        }
        announcer.announceChanges(locked);
    }
}
