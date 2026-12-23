package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.OrderChangedEvent;
import com.apirat.shop.contracts.events.OrderChangedEvent.Change;
import com.apirat.shop.contracts.events.OrderChangedEvent.Reason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Instant;

/** Tells other services what happened to a paid order. Call it in the transaction that changes the order. */
final class OrderNews {

    private OrderNews() {
    }

    static void publish(EventOutbox outbox, Order order, Change change, Reason reason, Instant now) {
        outbox.append(OrderChangedEvent.TOPIC, "order", order.id().toString(), now, new OrderChangedEvent(
                order.id(),
                order.customerKeycloakSub(),
                order.sellerKeycloakSub(),
                order.shopName(),
                change,
                reason,
                order.items().stream()
                        .map(item -> new OrderChangedEvent.Item(item.productId(), item.productName()))
                        .distinct()
                        .toList(),
                now));
    }
}
