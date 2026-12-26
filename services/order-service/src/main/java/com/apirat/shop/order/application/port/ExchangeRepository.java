package com.apirat.shop.order.application.port;

import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Shipment;
import java.time.Instant;
import java.util.UUID;

/** What customers want to have instead. The newest exchange of an order comes with it from {@link OrderRepository}. */
public interface ExchangeRepository {

    /** Returns false when the order had one before that was not sold out. */
    boolean insert(UUID orderId, Exchange exchange);

    /** REQUESTED or ACCEPTED to another status. {@code refusal} is null for all but REFUSED. */
    void change(UUID exchangeId, Exchange.Status status, String refusal);

    void markReserved(UUID exchangeId);

    void saveShipment(UUID exchangeId, Shipment shipment);

    /** The order becomes SHIPPED again, by another parcel. Returns false when it does not wait for that. */
    boolean shipReplacement(UUID orderId, Shipment shipment, Instant now);
}
