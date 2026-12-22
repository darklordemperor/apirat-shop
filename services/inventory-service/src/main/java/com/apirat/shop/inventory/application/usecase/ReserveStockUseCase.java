package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.inventory.application.port.ReservationRepository;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.model.ReservationStatus;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Inventory side of the checkout saga: reserve all or nothing, then take the stock when the checkout
 * is paid or give it back when it is cancelled.
 */
public class ReserveStockUseCase {

    private final StockRepository stock;
    private final ProductStockAnnouncer announcer;
    private final ReservationRepository reservations;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReserveStockUseCase(
            StockRepository stock,
            ProductStockAnnouncer announcer,
            ReservationRepository reservations,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock
    ) {
        this.stock = stock;
        this.announcer = announcer;
        this.reservations = reservations;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
    }

    public void onCheckoutStatusChanged(UUID eventId, CheckoutStatusChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, CheckoutStatusChangedEvent.TOPIC, now)) {
                switch (event.status()) {
                    case PENDING_STOCK -> reserve(event, now);
                    case PENDING_PAYMENT -> {
                        // Stock stays reserved while the customer pays
                    }
                    case PAID -> close(event.checkoutId(), ReservationStatus.COMMITTED, now);
                    case CANCELLED -> close(event.checkoutId(), ReservationStatus.RELEASED, now);
                }
            }
            return null;
        });
    }

    /**
     * Puts the units of a paid, unshipped order back on sale. The checkout event that takes them out may still
     * be on its way; both only add or subtract, so either order gives the same stock.
     */
    public void onOrderCancelled(UUID eventId, OrderCancelledEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, OrderCancelledEvent.TOPIC, now)) {
                Map<UUID, Integer> returned = event.items().stream().collect(Collectors.toMap(
                        OrderCancelledEvent.Item::variantId, OrderCancelledEvent.Item::quantity));
                List<StockItem> locked = stock.lockAll(returned.keySet());
                stock.adjust(returned, 1, 0, now);
                announcer.announceChanges(locked);
            }
            return null;
        });
    }

    private void reserve(CheckoutStatusChangedEvent event, Instant now) {
        Map<UUID, Integer> wanted = event.items().stream().collect(Collectors.toMap(
                CheckoutStatusChangedEvent.Item::variantId, CheckoutStatusChangedEvent.Item::quantity));
        Map<UUID, StockItem> locked = stock.lockAll(wanted.keySet()).stream()
                .collect(Collectors.toMap(StockItem::variantId, Function.identity()));
        boolean enough = wanted.entrySet().stream().allMatch(line -> {
            StockItem item = locked.get(line.getKey());
            return item != null && item.available() >= line.getValue();
        });

        ReservationStatus status = enough ? ReservationStatus.RESERVED : ReservationStatus.REJECTED;
        if (!reservations.insert(event.checkoutId(), status, wanted, now)) {
            return;
        }
        if (enough) {
            stock.adjust(wanted, 0, 1, now);
            announcer.announceChanges(locked.values());
        }
        outbox.append(StockReservationDecidedEvent.TOPIC, "checkout", event.checkoutId().toString(), now,
                new StockReservationDecidedEvent(event.checkoutId(), enough, now));
    }

    private void close(UUID checkoutId, ReservationStatus finalStatus, Instant now) {
        if (!reservations.close(checkoutId, finalStatus, now)) {
            // Rejected reservations hold nothing. Without any, remember the cancellation: a request that was
            // delayed or replayed from the dead-letter topic would otherwise hold stock forever
            if (finalStatus == ReservationStatus.RELEASED) {
                reservations.insert(checkoutId, ReservationStatus.RELEASED, Map.of(), now);
            }
            return;
        }
        Map<UUID, Integer> held = reservations.findQuantities(checkoutId);
        List<StockItem> locked = stock.lockAll(held.keySet());
        stock.adjust(held, finalStatus == ReservationStatus.COMMITTED ? -1 : 0, -1, now);
        announcer.announceChanges(locked);
    }
}
