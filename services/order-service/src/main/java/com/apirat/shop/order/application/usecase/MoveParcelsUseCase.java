package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.ParcelRepository;
import com.apirat.shop.order.application.port.ParcelRepository.DueParcel;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ParcelStep;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Plays the carrier. A real one would tell the same steps through its API.
 */
public class MoveParcelsUseCase {

    private static final int BATCH_SIZE = 100;

    private final ParcelRepository parcels;
    private final OrderRepository orders;
    private final OrderLifecycleUseCase lifecycle;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final Duration stepEvery;

    public MoveParcelsUseCase(
            ParcelRepository parcels,
            OrderRepository orders,
            OrderLifecycleUseCase lifecycle,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            Duration stepEvery) {
        this.parcels = parcels;
        this.orders = orders;
        this.lifecycle = lifecycle;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.stepEvery = stepEvery;
    }

    /** Moves every parcel that is due by one step. Returns how many. */
    public int moveDue() {
        return (int) parcels.findDue(Instant.now(clock), BATCH_SIZE).stream()
                .filter(parcel -> transactions.inTransaction(() -> move(parcel)))
                .count();
    }

    private boolean move(DueParcel parcel) {
        Instant now = Instant.now(clock);
        boolean delivered = parcel.step() == ParcelStep.DELIVERED;
        if (!parcels.reach(parcel, now, delivered ? null : now.plus(stepEvery))) {
            return false;
        }
        if (delivered) {
            Order order = orders.findById(parcel.orderId()).orElseThrow();
            if (parcel.returning()) {
                OrderNews.publish(outbox, order, Change.RETURN_DELIVERED, null, now);
            } else {
                lifecycle.collectCash(order, now);
                if (order.status() == OrderStatus.SHIPPED) { // Otherwise the customer already has it
                    OrderNews.publish(outbox, order, Change.DELIVERED, null, now);
                }
            }
        }
        return true;
    }
}
