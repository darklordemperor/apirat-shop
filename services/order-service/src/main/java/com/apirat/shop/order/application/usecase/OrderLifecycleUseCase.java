package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.order.application.port.BlockedSellers;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.OrderRepository.Earnings;
import com.apirat.shop.order.application.port.OrderRepository.OrderFilter;
import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * An order after payment: PAID -> SHIPPED -> COMPLETED, or CANCELLED with a refund before it ships.
 * Repeating an action that already happened returns the order unchanged, so retries are safe.
 */
public class OrderLifecycleUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderLifecycleUseCase.class);

    private static final int BATCH_SIZE = 100;

    private final OrderRepository orders;
    private final BlockedSellers blockedSellers;
    private final CouponRepository coupons;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final OrderDeadlines deadlines;
    private final BigDecimal commissionRate;

    public OrderLifecycleUseCase(
            OrderRepository orders,
            BlockedSellers blockedSellers,
            CouponRepository coupons,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            OrderDeadlines deadlines,
            BigDecimal commissionRate
    ) {
        this.orders = orders;
        this.blockedSellers = blockedSellers;
        this.coupons = coupons;
        this.processedEvents = processedEvents;
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.deadlines = deadlines;
        this.commissionRate = commissionRate;
    }

    public OrderPage listForCustomer(String customerKeycloakSub, OrderFilter filter, int page, int size) {
        return orders.findForCustomer(customerKeycloakSub, filter, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public OrderPage listForSeller(String sellerKeycloakSub, OrderFilter filter, int page, int size) {
        return orders.findForSeller(sellerKeycloakSub, filter, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public OrderPage listForAdmin(Set<OrderStatus> statuses, String numberOrPhone, int page, int size) {
        String text = numberOrPhone == null ? null : numberOrPhone.strip().toLowerCase(Locale.ROOT);
        return orders.findAll(statuses, text, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public Order getForCustomer(String customerKeycloakSub, UUID orderId) {
        return requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
    }

    public Order ship(String sellerKeycloakSub, UUID orderId) {
        requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        return change(orderId, OrderStatus.SHIPPED,
                () -> move(orderId, OrderStatus.PAID, OrderStatus.SHIPPED));
    }

    public Order confirmReceived(String customerKeycloakSub, UUID orderId) {
        requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return change(orderId, OrderStatus.COMPLETED, () -> complete(orderId));
    }

    /** What the seller will get when the paid orders are completed. */
    public Earnings getPendingEarnings(String sellerKeycloakSub) {
        return orders.sumPendingEarnings(sellerKeycloakSub, commissionRate);
    }

    public Order cancel(
            String customerKeycloakSub, UUID orderId, RefundOutcome simulatedRefundOutcome, boolean refundToWallet) {
        requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return change(orderId, OrderStatus.CANCELLED,
                () -> cancelPaid(orderId, CancelReason.CUSTOMER_CANCELLED, simulatedRefundOutcome, refundToWallet));
    }

    public void onRefundStatusChanged(UUID eventId, RefundStatusChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, RefundStatusChangedEvent.TOPIC, now)) {
                orders.updateRefundStatus(event.orderId(), RefundStatus.valueOf(event.status().name()), now);
                log.info("Refund of order {} is {}", event.orderId(), event.status());
            }
            return null;
        });
    }

    /** {@link #cancelOfBlockedSellers} acts on it, so an order paid a moment later is found too. */
    public void onUserBlocked(UUID eventId, UserBlockedEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, UserBlockedEvent.TOPIC, Instant.now(clock))) {
                blockedSellers.save(event.keycloakSub(), event.blocked(), event.updatedAt());
            }
            return null;
        });
    }

    /** Cancels and refunds what a blocked seller has not shipped. Returns how many were changed. */
    public int cancelOfBlockedSellers() {
        return changeEach(blockedSellers.findPaidOrders(BATCH_SIZE),
                id -> cancelPaid(id, CancelReason.SELLER_BLOCKED, RefundOutcome.SUCCESS, false));
    }

    /** Cancels and refunds paid orders the seller never shipped. Returns how many were changed. */
    public int cancelUnshipped() {
        return changeOverdue(OrderStatus.PAID, Instant.now(clock).minus(deadlines.shipWithin()),
                id -> cancelPaid(id, CancelReason.NOT_SHIPPED, RefundOutcome.SUCCESS, false));
    }

    /** Completes shipped orders the customer never confirmed. Returns how many were changed. */
    public int completeUnconfirmed() {
        return changeOverdue(OrderStatus.SHIPPED, Instant.now(clock).minus(deadlines.completeAfter()),
                this::complete);
    }

    private int changeOverdue(OrderStatus status, Instant changedUntil, Function<UUID, Boolean> change) {
        return changeEach(orders.findUnchangedSince(status, changedUntil, BATCH_SIZE), change);
    }

    /** One transaction per order; false means someone acted on it in the meantime. */
    private int changeEach(List<UUID> orderIds, Function<UUID, Boolean> change) {
        return (int) orderIds.stream().filter(id -> transactions.inTransaction(() -> change.apply(id))).count();
    }

    private boolean move(UUID orderId, OrderStatus from, OrderStatus to) {
        boolean moved = orders.transition(orderId, from, to, Instant.now(clock));
        if (moved) {
            log.info("Order {} is {}", orderId, to);
        }
        return moved;
    }

    private boolean complete(UUID orderId) {
        Instant now = Instant.now(clock);
        if (!move(orderId, OrderStatus.SHIPPED, OrderStatus.COMPLETED)) {
            return false;
        }
        String seller = orders.findById(orderId).orElseThrow().sellerKeycloakSub();
        Earnings earnings = orders.findEarnings(orderId, commissionRate);
        outbox.append(OrderCompletedEvent.TOPIC, "order", orderId.toString(), now, new OrderCompletedEvent(
                orderId, seller, earnings.sellerAmount(), earnings.commission(), now));
        return true;
    }

    private boolean cancelPaid(
            UUID orderId, CancelReason reason, RefundOutcome simulatedRefundOutcome, boolean refundToWallet) {
        Instant now = Instant.now(clock);
        if (!orders.cancelPaid(orderId, reason, now)) {
            return false;
        }
        log.info("Order {} is CANCELLED: {}", orderId, reason);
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
                refundToWallet,
                now));
        return true;
    }

    private Order change(UUID orderId, OrderStatus target, BooleanSupplier transition) {
        return transactions.inTransaction(() -> {
            boolean changed = transition.getAsBoolean();
            Order current = orders.findById(orderId).orElseThrow();
            if (!changed && current.status() != target) {
                throw new BusinessConflictException(
                        "order-status-changed", "Order is %s and cannot become %s".formatted(current.status(), target));
            }
            return current;
        });
    }

    private Order requireOwned(UUID orderId, Function<Order, String> owner, String keycloakSub) {
        return orders.findById(orderId)
                .filter(order -> owner.apply(order).equals(keycloakSub))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }
}
