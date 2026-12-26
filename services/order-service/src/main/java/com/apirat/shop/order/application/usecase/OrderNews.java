package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.OrderChangedEvent.Reason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Instant;
import java.util.function.Predicate;

/** Tells other services what happened to a paid order. Call it in the transaction that changes the order. */
final class OrderNews {

    private OrderNews() {}

    static void publish(EventOutbox outbox, Order order, Change change, Reason reason, Instant now) {
        outbox.append(
                OrderChangedEvent.TOPIC,
                "order",
                order.id().toString(),
                now,
                new OrderChangedEvent(
                        order.id(),
                        order.customerKeycloakSub(),
                        order.sellerKeycloakSub(),
                        order.shopName(),
                        change,
                        reason,
                        order.items().stream()
                                .filter(concerned(order, change))
                                .map(item -> new OrderChangedEvent.Item(item.productId(), item.productName()))
                                .distinct()
                                .toList(),
                        switch (change) {
                            case PAID -> order.total();
                            case REFUNDED ->
                                order.returnAccepted() ? order.returnRequest().refundAmount() : order.total();
                            default -> null;
                        },
                        now));
    }

    /** A return can be about a part of the order; then the rest of it is completed. */
    private static Predicate<OrderItem> concerned(Order order, Change change) {
        return switch (change) {
            case RETURN_REQUESTED, RETURN_REFUSED, RETURNED, RETURN_DELIVERED ->
                item -> order.returnedQuantity(item) > 0;
            case REFUNDED -> item -> !order.returnAccepted() || order.returnedQuantity(item) > 0;
            case COMPLETED -> item -> !order.returnAccepted() || order.returnedQuantity(item) < item.quantity();
            case PAID, CONFIRMED, SHIPPED, DELIVERED, CANCELLED -> item -> true;
        };
    }
}
