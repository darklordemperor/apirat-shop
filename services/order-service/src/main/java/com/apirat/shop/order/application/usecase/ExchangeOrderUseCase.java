package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.ExchangeStockDecidedEvent;
import com.apirat.shop.order.application.port.CatalogClient;
import com.apirat.shop.order.application.port.ExchangeRepository;
import com.apirat.shop.order.application.port.InventoryClient;
import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.ParcelRepository;
import com.apirat.shop.order.domain.exception.BusinessConflictException;
import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Exchange.Status;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderDeadlines;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.order.domain.model.VariantSnapshot;
import com.apirat.shop.support.port.ProcessedEvents;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * SHIPPED -> EXCHANGE_REQUESTED -> (seller accepts) EXCHANGE_ACCEPTED -> (seller sends the replacement) SHIPPED. When the
 * seller refuses, does not act in time, or the replacement is sold out, the order is SHIPPED again too, and the customer
 * can still ask for their money in {@link ReturnOrderUseCase}, where an admin decides if need be. No money moves here:
 * the replacement costs the same.
 */
public class ExchangeOrderUseCase {

    private static final Logger log = LoggerFactory.getLogger(ExchangeOrderUseCase.class);

    private final OrderRepository orders;
    private final ExchangeRepository exchanges;
    private final ExchangeNews news;
    private final OrderLifecycleUseCase lifecycle;
    private final ParcelRepository parcels;
    private final CatalogClient catalog;
    private final InventoryClient inventory;
    private final ProcessedEvents processedEvents;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final OrderDeadlines deadlines;

    public ExchangeOrderUseCase(
            OrderRepository orders,
            ExchangeRepository exchanges,
            ExchangeNews news,
            OrderLifecycleUseCase lifecycle,
            ParcelRepository parcels,
            CatalogClient catalog,
            InventoryClient inventory,
            ProcessedEvents processedEvents,
            TransactionRunner transactions,
            Clock clock,
            OrderDeadlines deadlines) {
        this.orders = orders;
        this.exchanges = exchanges;
        this.news = news;
        this.lifecycle = lifecycle;
        this.parcels = parcels;
        this.catalog = catalog;
        this.inventory = inventory;
        this.processedEvents = processedEvents;
        this.transactions = transactions;
        this.clock = clock;
        this.deadlines = deadlines;
    }

    /** All units of {@code variantId} for as many of {@code replacementVariantId}. */
    public Order request(
            String customerKeycloakSub, UUID orderId, UUID variantId, UUID replacementVariantId, String reason) {
        Order order = lifecycle.requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        if (order.status() == OrderStatus.EXCHANGE_REQUESTED) {
            return order;
        }
        OrderItem item = order.items().stream()
                .filter(bought -> bought.variantId().equals(variantId))
                .findFirst()
                .orElseThrow(ExchangeOrderUseCase::notPossible);
        VariantSnapshot replacement = requireReplacement(item, replacementVariantId);
        // Only to answer at once: the reservation decides
        if (inventory.findAvailability(List.of(replacementVariantId)).getOrDefault(replacementVariantId, 0)
                < item.quantity()) {
            throw new BusinessConflictException("exchange-sold-out", "There are not enough units of the other variant");
        }
        Instant now = Instant.now(clock);
        Exchange exchange = new Exchange(
                UUID.randomUUID(),
                variantId,
                replacementVariantId,
                replacement.optionLabel(),
                replacement.sku(),
                item.quantity(),
                reason,
                Status.REQUESTED,
                false,
                null,
                now,
                null);
        return lifecycle.change(orderId, OrderStatus.EXCHANGE_REQUESTED, () -> {
            if (!orders.transition(orderId, Set.of(OrderStatus.SHIPPED), OrderStatus.EXCHANGE_REQUESTED, now)) {
                return false;
            }
            if (!exchanges.insert(orderId, exchange)) {
                throw new BusinessConflictException("exchange-used", "An order can be exchanged only once");
            }
            lifecycle.collectCash(order, now);
            news.publish(order, exchange, Status.REQUESTED, false, now);
            return true;
        });
    }

    private VariantSnapshot requireReplacement(OrderItem item, UUID replacementVariantId) {
        if (item.variantId().equals(replacementVariantId)) {
            throw notPossible();
        }
        Map<UUID, VariantSnapshot> variants =
                catalog.findVariants(List.of(item.variantId(), replacementVariantId)).stream()
                        .collect(Collectors.toMap(VariantSnapshot::variantId, Function.identity()));
        VariantSnapshot replacement = variants.get(replacementVariantId);
        VariantSnapshot bought = variants.get(item.variantId());
        if (replacement == null
                || !replacement.productId().equals(item.productId())
                || !replacement.sellable()
                || replacement.preorderShipsOn() != null
                // Compared with today: the price of both may have changed since
                || replacement.price().compareTo(bought == null ? item.unitPrice() : bought.price()) != 0) {
            throw notPossible();
        }
        return replacement;
    }

    private static BusinessConflictException notPossible() {
        return new BusinessConflictException(
                "exchange-not-possible", "Only for another variant of the same product with the same price");
    }

    public Order accept(String sellerKeycloakSub, UUID orderId) {
        Order order = lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        if (order.status() == OrderStatus.EXCHANGE_REQUESTED
                && !order.exchange().stockReserved()) {
            throw new BusinessConflictException("exchange-stock-pending", "The stock is still being checked");
        }
        return lifecycle.change(orderId, OrderStatus.EXCHANGE_ACCEPTED, () -> {
            Instant now = Instant.now(clock);
            if (!orders.transition(
                    orderId, Set.of(OrderStatus.EXCHANGE_REQUESTED), OrderStatus.EXCHANGE_ACCEPTED, now)) {
                return false;
            }
            news.change(order, Status.ACCEPTED, null, false, now);
            return true;
        });
    }

    public Order refuse(String sellerKeycloakSub, UUID orderId, String refusal) {
        lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        return lifecycle.change(
                orderId,
                order -> order.exchange() != null && order.exchange().status() == Status.REFUSED,
                () -> end(orderId, OrderStatus.EXCHANGE_REQUESTED, Status.REFUSED, refusal));
    }

    /** The customer tells how the units go back. Telling it again corrects the tracking number. */
    public Order sendBack(String customerKeycloakSub, UUID orderId, Shipment shipment) {
        Order order = lifecycle.requireOwned(orderId, Order::customerKeycloakSub, customerKeycloakSub);
        if (order.exchange() == null
                || !Set.of(Status.ACCEPTED, Status.SHIPPED)
                        .contains(order.exchange().status())) {
            throw new BusinessConflictException("exchange-not-accepted", "The exchange is not accepted");
        }
        return lifecycle.change(orderId, current -> false, () -> {
            exchanges.saveShipment(order.exchange().id(), shipment);
            return true;
        });
    }

    /** {@code restock}: the units that came back can be sold again. */
    public Order shipReplacement(String sellerKeycloakSub, UUID orderId, Shipment shipment, boolean restock) {
        Order order = lifecycle.requireOwned(orderId, Order::sellerKeycloakSub, sellerKeycloakSub);
        OrderLifecycleUseCase.requireChosenCarrier(order, shipment);
        return lifecycle.change(
                orderId,
                current -> current.exchange() != null && current.exchange().status() == Status.SHIPPED,
                () -> {
                    Instant now = Instant.now(clock);
                    if (!exchanges.shipReplacement(orderId, shipment, now)) {
                        return false;
                    }
                    // Forgets the way of the first parcel
                    parcels.stop(orderId, false);
                    lifecycle.follow(orderId, shipment, now);
                    news.change(order, Status.SHIPPED, null, restock, now);
                    log.info("The replacement of order {} is on its way", orderId);
                    return true;
                });
    }

    public void onStockDecided(UUID eventId, ExchangeStockDecidedEvent event) {
        transactions.inTransaction(() -> {
            if (processedEvents.markProcessed(eventId, ExchangeStockDecidedEvent.TOPIC, Instant.now(clock))) {
                Order order = orders.findById(event.orderId()).orElseThrow();
                // An answer about an earlier exchange, or one that ended meanwhile, changes nothing
                if (order.exchange() != null && order.exchange().id().equals(event.exchangeId())) {
                    if (event.reserved()) {
                        exchanges.markReserved(event.exchangeId());
                    } else {
                        end(event.orderId(), OrderStatus.EXCHANGE_REQUESTED, Status.SOLD_OUT, null);
                    }
                }
            }
            return null;
        });
    }

    /** Ends the exchanges that a seller did not answer or send in time. Returns how many. */
    public int endOverdue() {
        Instant now = Instant.now(clock);
        return endOverdue(OrderStatus.EXCHANGE_REQUESTED, now, deadlines.answerReturnWithin())
                + endOverdue(OrderStatus.EXCHANGE_ACCEPTED, now, deadlines.exchangeWithin());
    }

    private int endOverdue(OrderStatus status, Instant now, Duration within) {
        return lifecycle.changeOverdue(status, now.minus(within), id -> end(id, status, Status.EXPIRED, null));
    }

    /** The customer keeps what they have, with the full time again to ask for their money. */
    private boolean end(UUID orderId, OrderStatus from, Status status, String refusal) {
        Instant now = Instant.now(clock);
        if (!orders.transition(orderId, Set.of(from), OrderStatus.SHIPPED, now)) {
            return false;
        }
        news.change(orders.findById(orderId).orElseThrow(), status, refusal, false, now);
        log.info("The exchange of order {} is {}", orderId, status);
        return true;
    }
}
