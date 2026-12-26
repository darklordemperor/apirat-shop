package com.apirat.shop.order.application.usecase;

import com.apirat.shop.contracts.events.ExchangeChangedEvent;
import com.apirat.shop.order.application.port.ExchangeRepository;
import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.support.port.EventOutbox;
import java.time.Instant;

/** Changes the state of an exchange and tells the other services, in the transaction that changes the order. */
public class ExchangeNews {

    private final ExchangeRepository exchanges;
    private final EventOutbox outbox;

    public ExchangeNews(ExchangeRepository exchanges, EventOutbox outbox) {
        this.exchanges = exchanges;
        this.outbox = outbox;
    }

    void change(Order order, Exchange.Status status, String refusal, boolean restocked, Instant now) {
        exchanges.change(order.exchange().id(), status, refusal);
        publish(order, order.exchange(), status, restocked, now);
    }

    void publish(Order order, Exchange exchange, Exchange.Status status, boolean restocked, Instant now) {
        OrderItem item = order.items().stream()
                .filter(bought -> bought.variantId().equals(exchange.variantId()))
                .findFirst()
                .orElseThrow();
        outbox.append(
                ExchangeChangedEvent.TOPIC,
                "order",
                order.id().toString(),
                now,
                new ExchangeChangedEvent(
                        exchange.id(),
                        order.id(),
                        order.customerKeycloakSub(),
                        order.sellerKeycloakSub(),
                        order.shopName(),
                        item.productId(),
                        item.productName(),
                        exchange.variantId(),
                        exchange.replacementVariantId(),
                        exchange.quantity(),
                        ExchangeChangedEvent.Status.valueOf(status.name()),
                        restocked,
                        now));
    }
}
