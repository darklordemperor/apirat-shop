package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.CashCollectedEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent;
import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.OrderChangedEvent.Reason;
import com.apirat.shop.contracts.events.OrderCompletedEvent;
import com.apirat.shop.contracts.events.RefundStatusChangedEvent;
import com.apirat.shop.contracts.events.UserBlockedEvent;
import com.apirat.shop.order.application.port.BlockedSellers;
import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.OrderRepository.OrderFilter;
import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.application.port.ParcelRepository;
import com.apirat.shop.order.application.port.SellerEarnings;
import com.apirat.shop.order.application.port.SellerEarnings.Earnings;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.Shipment;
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
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * An order after payment: PAID -> SHIPPED -> COMPLETED, or CANCELLED with a refund before it ships. One that is paid on
 * delivery is CANCELLED also after it shipped, when the customer does not accept the parcel.
 * What happens when the customer wants to return it is in {@link ReturnOrderUseCase}.
 * Repeating an action that already happened returns the order unchanged, so retries are safe.
 */
public class OrderLifecycleUseCase {

    private static final Logger log = LoggerFactory.getLogger(OrderLifecycleUseCase.class);

    private static final int BATCH_SIZE = 100;
    private static final Set<OrderStatus> UNCONFIRMED = Set.of(
            OrderStatus.SHIPPED,
            OrderStatus.EXCHANGE_REQUESTED,
            OrderStatus.RETURN_REQUESTED,
            OrderStatus.RETURN_DISPUTED);

    private final OrderRepository orders;
    private final SellerEarnings earnings;
    private final BlockedSellers blockedSellers;
    private final CouponRepository coupons;
    private final SaleClaims saleClaims;
    private final LoyaltyPoints points;
    private final ParcelRepository parcels;
    private final ExchangeNews exchanges;
    private final ProcessedEvents processedEvents;
    private final EventOutbox outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final OrderDeadlines deadlines;
    private final BigDecimal commissionRate;

    public OrderLifecycleUseCase(
            OrderRepository orders,
            SellerEarnings earnings,
            BlockedSellers blockedSellers,
            CouponRepository coupons,
            SaleClaims saleClaims,
            LoyaltyPoints points,
            ParcelRepository parcels,
            ExchangeNews exchanges,
            ProcessedEvents processedEvents,
            EventOutbox outbox,
            TransactionRunner transactions,
            Clock clock,
            OrderDeadlines deadlines,
            BigDecimal commissionRate) {
        this.orders = orders;
        this.earnings = earnings;
        this.blockedSellers = blockedSellers;
        this.coupons = coupons;
        this.saleClaims = saleClaims;
        this.points = points;
        this.parcels = parcels;
        this.exchanges = exchanges;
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

    /** What a seller can send in one go. */
    public OrderPage listToShip(String sellerKeycloakSub) {
        return orders.findToShip(sellerKeycloakSub, 50);
    }

    public OrderPage listForAdmin(Set<OrderStatus> statuses, String numberOrPhone, int page, int size) {
        String text = numberOrPhone == null ? null : numberOrPhone.strip().toLowerCase(Locale.ROOT);
        return orders.findAll(statuses, text, Math.max(0, page), Math.clamp(size, 1, 50));
    }

    public Order getForCustomer(String customerKeycloakSub, UUID orderId) {
        return requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
    }

    public Order ship(String sellerKeycloakSub, UUID orderId, Shipment shipment) {
        requireChosenCarrier(requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub), shipment);
        return change(orderId, OrderStatus.SHIPPED, () -> ship(orderId, shipment));
    }

    /** For a mistyped tracking number. It does not move the deadline of the order. */
    public Order correctShipment(String sellerKeycloakSub, UUID orderId, Shipment shipment) {
        requireChosenCarrier(requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub), shipment);
        return change(orderId, order -> false, () -> {
            Instant now = Instant.now(clock);
            boolean corrected = orders.correctShipment(orderId, shipment, now);
            if (corrected) {
                follow(orderId, shipment, now);
            }
            return corrected;
        });
    }

    /** Nobody tells where a parcel is that the shop brings itself. */
    void follow(UUID orderId, Shipment shipment, Instant now) {
        if (shipment.carrier() == Carrier.SHOP) {
            parcels.stop(orderId, false);
        } else {
            parcels.start(orderId, false, now);
        }
    }

    /** The customer paid for the carrier they chose. */
    static void requireChosenCarrier(Order order, Shipment shipment) {
        if (order.delivery() != null && !order.delivery().allows(shipment.carrier())) {
            throw new BusinessConflictException("carrier-differs", "The customer chose another carrier");
        }
    }

    /** Also takes back a request for a return or an exchange that is not decided yet. */
    public Order confirmReceived(String customerKeycloakSub, UUID orderId) {
        requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return change(orderId, OrderStatus.COMPLETED, () -> {
            boolean completed = complete(orderId, UNCONFIRMED, null);
            if (completed) {
                withdrawExchange(orders.findById(orderId).orElseThrow());
            }
            return completed;
        });
    }

    private void withdrawExchange(Order order) {
        if (order.exchange() != null && order.exchange().status() == Exchange.Status.REQUESTED) {
            exchanges.change(order, Exchange.Status.WITHDRAWN, null, false, Instant.now(clock));
        }
    }

    /** What the seller will get when the paid orders are completed. */
    public Earnings getPendingEarnings(String sellerKeycloakSub) {
        return earnings.pendingOf(sellerKeycloakSub, commissionRate);
    }

    public Order cancel(
            String customerKeycloakSub, UUID orderId, RefundOutcome simulatedRefundOutcome, boolean refundToWallet) {
        requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return change(
                orderId,
                OrderStatus.CANCELLED,
                () -> cancelPaid(orderId, CancelReason.CUSTOMER_CANCELLED, simulatedRefundOutcome, refundToWallet));
    }

    /** The parcel of an order that is paid on delivery is back at the seller, so the units go on sale again. */
    public Order markNotAccepted(String sellerKeycloakSub, UUID orderId) {
        requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        return change(orderId, order -> order.cancelReason() == CancelReason.NOT_ACCEPTED, () -> {
            Instant now = Instant.now(clock);
            if (!orders.cancelNotAccepted(orderId, now)) {
                return false;
            }
            parcels.stop(orderId, false);
            afterCancelling(orderId, CancelReason.NOT_ACCEPTED, RefundOutcome.SUCCESS, false, now);
            return true;
        });
    }

    /**
     * The carrier takes the money when it hands the parcel over, so this is for the first sign that the customer has
     * it. Does nothing for other orders, and when it was done already.
     */
    void collectCash(Order order, Instant now) {
        if (order.cash() != null && orders.collectCash(order.id(), now)) {
            outbox.append(CashCollectedEvent.TOPIC, "order", order.id().toString(), now, cashOf(order, now));
        }
    }

    static CashCollectedEvent cashOf(Order order, Instant collectedAt) {
        return new CashCollectedEvent(
                order.id(), order.checkoutId(), order.customerKeycloakSub(), order.total(), collectedAt);
    }

    public void onRefundStatusChanged(UUID eventId, RefundStatusChangedEvent event) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            if (processedEvents.markProcessed(eventId, RefundStatusChangedEvent.TOPIC, now)) {
                RefundStatus status = RefundStatus.valueOf(event.status().name());
                boolean changed = orders.updateRefundStatus(event.orderId(), status, now);
                if (changed && status == RefundStatus.SUCCEEDED) {
                    OrderNews.publish(
                            outbox, orders.findById(event.orderId()).orElseThrow(), Change.REFUNDED, null, now);
                }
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
        return changeEach(
                blockedSellers.findPaidOrders(BATCH_SIZE),
                id -> cancelPaid(id, CancelReason.SELLER_BLOCKED, RefundOutcome.SUCCESS, false));
    }

    /** Cancels and refunds paid orders the seller never shipped. Returns how many were changed. */
    public int cancelUnshipped() {
        return changeOverdue(
                OrderStatus.PAID,
                Instant.now(clock).minus(deadlines.shipWithin()),
                id -> cancelPaid(id, CancelReason.NOT_SHIPPED, RefundOutcome.SUCCESS, false));
    }

    /** Completes shipped orders the customer never confirmed. Returns how many were changed. */
    public int completeUnconfirmed() {
        return changeOverdue(
                OrderStatus.SHIPPED,
                Instant.now(clock).minus(deadlines.completeAfter()),
                id -> complete(id, Set.of(OrderStatus.SHIPPED), Reason.NOT_CONFIRMED));
    }

    int changeOverdue(OrderStatus status, Instant changedUntil, Function<UUID, Boolean> change) {
        return changeEach(orders.findUnchangedSince(status, changedUntil, BATCH_SIZE), change);
    }

    /** One transaction per order; false means someone acted on it in the meantime. */
    private int changeEach(List<UUID> orderIds, Function<UUID, Boolean> change) {
        return (int) orderIds.stream()
                .filter(id -> transactions.inTransaction(() -> change.apply(id)))
                .count();
    }

    private boolean ship(UUID orderId, Shipment shipment) {
        Instant now = Instant.now(clock);
        boolean shipped = orders.ship(orderId, shipment, now);
        if (shipped) {
            follow(orderId, shipment, now);
            log.info("Order {} is SHIPPED by {}", orderId, shipment.carrier());
            OrderNews.publish(outbox, orders.findById(orderId).orElseThrow(), Change.SHIPPED, null, now);
        }
        return shipped;
    }

    /** Pays the seller, and gives the customer their points. {@code reason} is null when the customer confirmed. */
    boolean complete(UUID orderId, Set<OrderStatus> from, Reason reason) {
        Instant now = Instant.now(clock);
        if (!orders.transition(orderId, from, OrderStatus.COMPLETED, now)) {
            return false;
        }
        log.info("Order {} is COMPLETED", orderId);
        Order order = orders.findById(orderId).orElseThrow();
        collectCash(order, now);
        points.earn(order, now);
        OrderNews.publish(outbox, order, Change.COMPLETED, reason, now);
        Earnings earned = earnings.ofOrder(orderId, commissionRate);
        outbox.append(
                OrderCompletedEvent.TOPIC,
                "order",
                orderId.toString(),
                now,
                new OrderCompletedEvent(
                        orderId, order.sellerKeycloakSub(), earned.sellerAmount(), earned.commission(), now));
        return true;
    }

    private boolean cancelPaid(
            UUID orderId, CancelReason reason, RefundOutcome simulatedRefundOutcome, boolean refundToWallet) {
        Instant now = Instant.now(clock);
        if (!orders.cancelPaid(orderId, reason, now)) {
            return false;
        }
        afterCancelling(orderId, reason, simulatedRefundOutcome, refundToWallet, now);
        return true;
    }

    private void afterCancelling(
            UUID orderId,
            CancelReason reason,
            RefundOutcome simulatedRefundOutcome,
            boolean refundToWallet,
            Instant now) {
        log.info("Order {} is CANCELLED: {}", orderId, reason);
        Order order = orders.findById(orderId).orElseThrow();
        saleClaims.giveBack(List.of(orderId), now);
        coupons.returnUses(order.checkoutId(), now);
        points.giveBack(order, now);
        OrderNews.publish(
                outbox,
                order,
                Change.CANCELLED,
                reason == CancelReason.CUSTOMER_CANCELLED ? null : Reason.valueOf(reason.name()),
                now);
        outbox.append(
                OrderCancelledEvent.TOPIC,
                "order",
                orderId.toString(),
                now,
                new OrderCancelledEvent(
                        orderId,
                        order.checkoutId(),
                        order.cash() == null ? order.total() : null,
                        order.items().stream()
                                .map(item -> new OrderCancelledEvent.Item(item.variantId(), item.quantity()))
                                .toList(),
                        simulatedRefundOutcome,
                        refundToWallet,
                        now));
    }

    Order change(UUID orderId, OrderStatus target, BooleanSupplier transition) {
        return change(orderId, order -> order.status() == target, transition);
    }

    public int countOpen(String customerKeycloakSub) {
        return orders.countOpen(customerKeycloakSub);
    }

    /** {@code reached} tells whether the order already is what the caller wants, so repeating a request is safe. */
    Order change(UUID orderId, Predicate<Order> reached, BooleanSupplier transition) {
        return transactions.inTransaction(() -> {
            boolean changed = transition.getAsBoolean();
            Order current = orders.findById(orderId).orElseThrow();
            if (!changed && !reached.test(current)) {
                throw new BusinessConflictException(
                        "order-status-changed", "Not possible any more: the order is " + current.status());
            }
            return current;
        });
    }

    Order requireOwned(UUID orderId, Function<Order, String> owner, String keycloakSub) {
        return orders.findById(orderId)
                .filter(order -> owner.apply(order).equals(keycloakSub))
                .orElseThrow(() -> new ResourceNotFoundException("Order not found"));
    }
}
