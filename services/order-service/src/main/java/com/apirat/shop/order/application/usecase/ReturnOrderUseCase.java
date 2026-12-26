package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderCancelledEvent.RefundOutcome;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.OrderChangedEvent.Reason;
import com.apirat.shop.contracts.events.OrderReturnedEvent;
import com.apirat.shop.contracts.events.ReturnRestockedEvent;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.application.port.ParcelRepository;
import com.apirat.shop.order.application.port.ReturnRepository;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.exception.ResourceNotFoundException;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ReturnItem;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Clock;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SHIPPED -> RETURN_REQUESTED -> (seller accepts) RETURNED, or (seller refuses) RETURN_DISPUTED, where an admin decides
 * between RETURNED and COMPLETED. The seller is paid on COMPLETED only, so a return never takes money back from them.
 * When only a part of the order is returned, the rest of it is COMPLETED at once.
 */
public class ReturnOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(ReturnOrderUseCase.class);

    private final OrderRepository orders;
    private final ReturnRepository returns;
    private final ParcelRepository parcels;
    private final OrderLifecycleUseCase lifecycle;
    private final LoyaltyPoints points;
    private final AdminActionLog actions;
    private final EventOutbox outbox;
    private final Clock clock;
    private final OrderDeadlines deadlines;

    public ReturnOrderUseCase(
            OrderRepository orders,
            ReturnRepository returns,
            ParcelRepository parcels,
            OrderLifecycleUseCase lifecycle,
            LoyaltyPoints points,
            AdminActionLog actions,
            EventOutbox outbox,
            Clock clock,
            OrderDeadlines deadlines) {
        this.orders = orders;
        this.returns = returns;
        this.parcels = parcels;
        this.lifecycle = lifecycle;
        this.points = points;
        this.actions = actions;
        this.outbox = outbox;
        this.clock = clock;
        this.deadlines = deadlines;
    }

    public OrderPage listDisputed(int page, int size) {
        return returns.findDisputed(Math.max(0, page), Math.clamp(size, 1, 50));
    }

    /**
     * {@code wanted} says how many units of which variants; nothing means the whole order. The choices about the refund
     * are kept until the return is accepted.
     */
    public Order request(
            String customerKeycloakSub,
            UUID orderId,
            Map<UUID, Integer> wanted,
            String reason,
            RefundOutcome simulatedRefundOutcome,
            boolean refundToWallet) {
        Order order = lifecycle.requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        return lifecycle.change(orderId, OrderStatus.RETURN_REQUESTED, () -> {
            Instant now = Instant.now(clock);
            // Cash cannot go back the way it came
            boolean toWallet = refundToWallet || order.cash() != null;
            boolean requested = returns.request(
                    orderId, order.requestReturn(wanted, reason, toWallet, simulatedRefundOutcome.name(), now));
            if (requested) {
                lifecycle.collectCash(order, now);
                publish(orderId, Change.RETURN_REQUESTED, now);
            }
            return requested;
        });
    }

    public Order accept(String sellerKeycloakSub, UUID orderId) {
        lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        return lifecycle.change(
                orderId, Order::returnAccepted, () -> accept(orderId, OrderStatus.RETURN_REQUESTED, null));
    }

    /**
     * The customer tells how the units go back. It moves no money: that happened when the return was accepted. Telling
     * it again corrects the tracking number.
     */
    public Order sendBack(String customerKeycloakSub, UUID orderId, Shipment shipment) {
        Order order = lifecycle.requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        if (!order.returnAccepted()) {
            throw new BusinessConflictException("return-not-accepted", "The return is not accepted");
        }
        return lifecycle.change(orderId, current -> false, () -> {
            returns.saveShipment(orderId, shipment);
            parcels.start(orderId, true, Instant.now(clock));
            return true;
        });
    }

    /**
     * Puts returned units back on sale. The seller says once how many of each, after looking at them; the others stay
     * out of stock.
     */
    public Order restock(String sellerKeycloakSub, UUID orderId, Map<UUID, Integer> quantities) {
        Order order = lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        if (!order.returnAccepted()) {
            throw new BusinessConflictException("order-status-changed", "Nothing of this order was returned");
        }
        Map<UUID, Integer> returned = order.returnRequest().items().stream()
                .collect(Collectors.toMap(ReturnItem::variantId, ReturnItem::quantity));
        if (quantities.isEmpty()
                || quantities.entrySet().stream()
                        .anyMatch(entry ->
                                entry.getValue() < 1 || entry.getValue() > returned.getOrDefault(entry.getKey(), 0))) {
            throw new BusinessConflictException("return-items-invalid", "These units were not returned");
        }
        return lifecycle.change(orderId, current -> false, () -> {
            Instant now = Instant.now(clock);
            if (!returns.restock(orderId, quantities, now)) {
                throw new BusinessConflictException("already-restocked", "The seller already did this for the order");
            }
            outbox.append(
                    ReturnRestockedEvent.TOPIC,
                    "order",
                    orderId.toString(),
                    now,
                    new ReturnRestockedEvent(
                            orderId,
                            quantities.entrySet().stream()
                                    .map(entry -> new ReturnRestockedEvent.Item(
                                            order.variantAtCustomer(entry.getKey()), entry.getValue()))
                                    .toList(),
                            now));
            return true;
        });
    }

    public Order refuse(String sellerKeycloakSub, UUID orderId, String refusal) {
        lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        return lifecycle.change(orderId, OrderStatus.RETURN_DISPUTED, () -> {
            Instant now = Instant.now(clock);
            return returns.refuse(orderId, refusal, now) && publish(orderId, Change.RETURN_REFUSED, now);
        });
    }

    /** {@code refund} sides with the customer; otherwise the order is completed and the seller is paid. */
    public Order decide(UUID orderId, boolean refund, Admin admin, String reason) {
        Order order = orders.findById(orderId).orElseThrow(() -> new ResourceNotFoundException("Order not found"));
        Predicate<Order> reached = current -> refund
                ? current.returnAccepted()
                : current.status() == OrderStatus.COMPLETED && !current.returnAccepted();
        return lifecycle.change(orderId, reached, () -> {
            boolean decided = refund
                    ? accept(orderId, OrderStatus.RETURN_DISPUTED, Reason.RETURN_ACCEPTED_BY_ADMIN)
                    : lifecycle.complete(orderId, Set.of(OrderStatus.RETURN_DISPUTED), Reason.RETURN_REJECTED_BY_ADMIN);
            if (decided) {
                returns.saveDecision(orderId, reason);
                String number = orderId.toString().substring(0, 8).toUpperCase(Locale.ROOT);
                actions.append(
                        admin,
                        refund ? "RETURN_ACCEPTED" : "RETURN_REJECTED",
                        new Target(orderId, number + " " + order.shopName()),
                        reason,
                        Instant.now(clock));
            }
            return decided;
        });
    }

    /** Accepts the returns that a seller did not answer in time. Returns how many were changed. */
    public int acceptUnanswered() {
        return lifecycle.changeOverdue(
                OrderStatus.RETURN_REQUESTED,
                Instant.now(clock).minus(deadlines.answerReturnWithin()),
                id -> accept(id, OrderStatus.RETURN_REQUESTED, Reason.RETURN_NOT_ANSWERED));
    }

    /** {@code reason} is null when the seller accepted. */
    private boolean accept(UUID orderId, OrderStatus from, Reason reason) {
        Instant now = Instant.now(clock);
        if (!returns.accept(orderId, from, now)) {
            return false;
        }
        log.info("Order {} is RETURNED", orderId);
        Order order = orders.findById(orderId).orElseThrow();
        points.giveBack(order, order.returnRequest().pointsBack(), now);
        OrderNews.publish(outbox, order, Change.RETURNED, reason, now);
        outbox.append(
                OrderReturnedEvent.TOPIC,
                "order",
                orderId.toString(),
                now,
                new OrderReturnedEvent(
                        orderId,
                        order.checkoutId(),
                        order.returnRequest().refundAmount(),
                        RefundOutcome.valueOf(order.returnRequest().simulatedRefundOutcome()),
                        order.returnRequest().refundToWallet(),
                        order.cash() == null
                                ? null
                                : OrderLifecycleUseCase.cashOf(
                                        order, order.cash().collectedAt()),
                        now));
        if (!order.returnsEverything()) {
            lifecycle.complete(orderId, Set.of(OrderStatus.RETURNED), null);
        }
        return true;
    }

    private boolean publish(UUID orderId, Change change, Instant now) {
        OrderNews.publish(outbox, orders.findById(orderId).orElseThrow(), change, null, now);
        return true;
    }
}
