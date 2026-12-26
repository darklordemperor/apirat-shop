package com.apirat.shop.inventory.application.usecase;

import com.apirat.shop.contracts.events.CheckoutStatusChangedEvent;
import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.StockReservationDecidedEvent;
import com.apirat.shop.inventory.application.port.ReservationRepository;
import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.model.MovementReason;
import com.apirat.shop.inventory.domain.model.ReservationStatus;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Inventory side of the checkout saga: reserve all or nothing, then take the stock when the checkout
 * is paid or give it back when it is cancelled.
 */
public class ReserveStockUseCase {

    private final StockRepository stock;
    private final StockMover mover;
    private final ProductStockAnnouncer announcer;
    private final ReservationRepository reservations;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ReserveStockUseCase(
            StockRepository stock,
            StockMover mover,
            ProductStockAnnouncer announcer,
            ReservationRepository reservations,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock) {
        this.stock = stock;
        this.mover = mover;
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
                    case PAID -> take(event, now);
                    case CANCELLED -> release(event.checkoutId(), now);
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
                Map<UUID, Integer> returned = event.items().stream()
                        .collect(Collectors.toMap(
                                OrderCancelledEvent.Item::variantId, OrderCancelledEvent.Item::quantity));
                mover.add(
                        returned,
                        MovementReason.CANCELLED,
                        ManageStockUseCase.ordersOf(returned.keySet(), event.orderId()),
                        now);
            }
            return null;
        });
    }

    /** An exchange has a reservation of its own, under its own id. */
    public void onExchangeChanged(UUID eventId, ExchangeChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, ExchangeChangedEvent.TOPIC, now)) {
                switch (event.status()) {
                    case REQUESTED ->
                        reserve(event.exchangeId(), Map.of(event.replacementVariantId(), event.quantity()), now)
                                .ifPresent(enough -> outbox.append(
                                        ExchangeStockDecidedEvent.TOPIC,
                                        "exchange",
                                        event.orderId().toString(),
                                        now,
                                        new ExchangeStockDecidedEvent(
                                                event.exchangeId(), event.orderId(), enough, now)));
                    case ACCEPTED -> {
                        // Stays reserved until the shop sends it
                    }
                    case SHIPPED -> exchange(event, now);
                    case REFUSED, SOLD_OUT, EXPIRED, WITHDRAWN -> release(event.exchangeId(), now);
                }
            }
            return null;
        });
    }

    private void exchange(ExchangeChangedEvent event, Instant now) {
        if (reservations.close(event.exchangeId(), ReservationStatus.COMMITTED, now)) {
            mover.takeReserved(
                    reservations.findQuantities(event.exchangeId()),
                    Map.of(event.replacementVariantId(), event.orderId()),
                    now);
        }
        if (event.restocked()) {
            mover.add(
                    Map.of(event.variantId(), event.quantity()),
                    MovementReason.RETURNED,
                    Map.of(event.variantId(), event.orderId()),
                    now);
        }
    }

    private void reserve(CheckoutStatusChangedEvent event, Instant now) {
        Map<UUID, Integer> wanted = event.items().stream()
                .collect(Collectors.toMap(
                        CheckoutStatusChangedEvent.Item::variantId, CheckoutStatusChangedEvent.Item::quantity));
        reserve(event.checkoutId(), wanted, now)
                .ifPresent(enough -> outbox.append(
                        StockReservationDecidedEvent.TOPIC,
                        "checkout",
                        event.checkoutId().toString(),
                        now,
                        new StockReservationDecidedEvent(event.checkoutId(), enough, now)));
    }

    /** All or nothing. Empty when there was a decision for this id before. */
    private Optional<Boolean> reserve(UUID id, Map<UUID, Integer> wanted, Instant now) {
        Map<UUID, StockItem> locked = stock.lockAll(wanted.keySet()).stream()
                .collect(Collectors.toMap(StockItem::variantId, Function.identity()));
        boolean enough = wanted.entrySet().stream().allMatch(line -> {
            StockItem item = locked.get(line.getKey());
            return item != null && item.available() >= line.getValue();
        });

        ReservationStatus status = enough ? ReservationStatus.RESERVED : ReservationStatus.REJECTED;
        if (!reservations.insert(id, status, wanted, now)) {
            return Optional.empty();
        }
        if (enough) {
            stock.adjust(wanted, 0, 1, now);
            announcer.announceChanges(locked.values());
            announcer.warnOfLowStock(locked.values(), wanted, now);
        }
        return Optional.of(enough);
    }

    private void take(CheckoutStatusChangedEvent event, Instant now) {
        // Rejected reservations hold nothing
        if (reservations.close(event.checkoutId(), ReservationStatus.COMMITTED, now)) {
            Map<UUID, UUID> orders = event.items().stream()
                    .filter(item -> item.orderId() != null)
                    .collect(Collectors.toMap(
                            CheckoutStatusChangedEvent.Item::variantId, CheckoutStatusChangedEvent.Item::orderId));
            mover.takeReserved(reservations.findQuantities(event.checkoutId()), orders, now);
        }
    }

    private void release(UUID checkoutId, Instant now) {
        if (!reservations.close(checkoutId, ReservationStatus.RELEASED, now)) {
            // Without any, remember the cancellation: a request that was delayed or replayed from the dead-letter
            // topic would otherwise hold stock forever
            reservations.insert(checkoutId, ReservationStatus.RELEASED, Map.of(), now);
            return;
        }
        Map<UUID, Integer> held = reservations.findQuantities(checkoutId);
        List<StockItem> locked = stock.lockAll(held.keySet());
        stock.adjust(held, 0, -1, now);
        announcer.announceChanges(locked);
    }
}
