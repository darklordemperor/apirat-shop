package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.EventOutbox;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.application.port.ProcessedEvents;
import com.apirat.shop.order.application.port.TransactionRunner;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/**
 * An order after payment: PAID -> SHIPPED -> COMPLETED, or CANCELLED with a refund before it ships.
 * Repeating an action that already happened returns the order unchanged, so retries are safe.
 */
public class OrderLifecycleUseCase {

    private static final int TIMEOUT_BATCH_SIZE = 100;

    private final OrderRepository orders;
    private final CouponRepository coupons;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final OrderDeadlines deadlines;

    public OrderLifecycleUseCase(
            OrderRepository orders,
            CouponRepository coupons,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            OrderDeadlines deadlines
    ) {
        this.orders = orders;
        this.coupons = coupons;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.deadlines = deadlines;
    }

    public OrderPage listForCustomer(String customerKeycloakSub, int page, int size) {
        return orders.findForCustomer(customerKeycloakSub, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public OrderPage listForSeller(String sellerKeycloakSub, OrderStatus status, int page, int size) {
        return orders.findForSeller(sellerKeycloakSub, status, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public Order ship(String sellerKeycloakSub, UUID orderId) {
        requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        return change(orderId, OrderStatus.SHIPPED,
                () -> orders.transition(orderId, OrderStatus.PAID, OrderStatus.SHIPPED, Instant.now(clock)));
    }

    public Order confirmReceived(String customerKeycloakSub, UUID orderId) {
        requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return change(orderId, OrderStatus.COMPLETED,
                () -> orders.transition(orderId, OrderStatus.SHIPPED, OrderStatus.COMPLETED, Instant.now(clock)));
    }

    public Order cancel(String customerKeycloakSub, UUID orderId, RefundOutcome simulatedRefundOutcome) {
        requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return change(orderId, OrderStatus.CANCELLED,
                () -> cancelPaid(orderId, CancelReason.CUSTOMER_CANCELLED, simulatedRefundOutcome));
    }

    public void onRefundStatusChanged(UUID eventId, RefundStatusChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, RefundStatusChangedEvent.TOPIC, now)) {
                orders.updateRefundStatus(event.orderId(), RefundStatus.valueOf(event.status().name()), now);
            }
            return null;
        });
    }

    /** Cancels and refunds paid orders the seller never shipped. Returns how many were changed. */
    public int cancelUnshipped() {
        return changeOverdue(OrderStatus.PAID, Instant.now(clock).minus(deadlines.shipWithin()),
                id -> cancelPaid(id, CancelReason.NOT_SHIPPED, RefundOutcome.SUCCESS));
    }

    /** Completes shipped orders the customer never confirmed. Returns how many were changed. */
    public int completeUnconfirmed() {
        return changeOverdue(OrderStatus.SHIPPED, Instant.now(clock).minus(deadlines.completeAfter()),
                id -> orders.transition(id, OrderStatus.SHIPPED, OrderStatus.COMPLETED, Instant.now(clock)));
    }

    private int changeOverdue(OrderStatus status, Instant changedUntil, Function<UUID, Boolean> change) {
        List<UUID> overdue = orders.findUnchangedSince(status, changedUntil, TIMEOUT_BATCH_SIZE);
        // One transaction per order; false means someone acted on it in the meantime
        return (int) overdue.stream().filter(id -> transactions.inTransaction(() -> change.apply(id))).count();
    }

    private boolean cancelPaid(UUID orderId, CancelReason reason, RefundOutcome simulatedRefundOutcome) {
        Instant now = Instant.now(clock);
        if (!orders.cancelPaid(orderId, reason, now)) {
            return false;
        }
        Order order = orders.findById(orderId).orElseThrow();
        coupons.returnUses(order.checkoutId(), now);
        outbox.append(OrderCancelledEvent.TOPIC, "order", orderId.toString(), now, new OrderCancelledEvent(
                orderId,
                order.checkoutId(),
                order.total(),
                order.items().stream()
                        .map(item -> new OrderCancelledEvent.Item(item.variantId(), item.quantity()))
                        .toList(),
                simulatedRefundOutcome,
                now));
        return true;
    }

    private Order change(UUID orderId, OrderStatus target, BooleanSupplier transition) {
        return transactions.inTransaction(() -> {
            boolean changed = transition.getAsBoolean();
            Order current = orders.findById(orderId).orElseThrow();
            if (!changed && current.status() != target) {
                throw new BusinessConflictException(
                        "Order is %s and cannot become %s".formatted(current.status(), target));
            }
            return current;
        });
    }

    private void requireOwned(UUID orderId, Function<Order, String> owner, String keycloakSub) {
        orders.findById(orderId)
                .filter(order -> owner.apply(order).equals(keycloakSub))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }
}
