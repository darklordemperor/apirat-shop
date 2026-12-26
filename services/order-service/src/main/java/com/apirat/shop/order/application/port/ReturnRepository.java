package com.apirat.shop.order.application.port;

import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ReturnRequest;
import com.apirat.shop.order.domain.model.Shipment;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** What customers send back. The order itself is in {@link OrderRepository}. */
public interface ReturnRepository {

    /** Those an admin has to decide about, longest waiting first. */
    OrderPage findDisputed(int page, int size);

    /** SHIPPED to RETURN_REQUESTED. Returns false when the order is not SHIPPED. */
    boolean request(UUID id, ReturnRequest request);

    /** RETURN_REQUESTED to RETURN_DISPUTED. Returns false when there is no request to answer. */
    boolean refuse(UUID id, String refusal, Instant now);

    /**
     * To RETURNED with a refund pending, even if it is only about a part of the order. Returns false when the order is
     * not in the expected state.
     */
    boolean accept(UUID id, OrderStatus from, Instant now);

    /**
     * Remembers how many of the returned units can be sold again. Returns false when the seller already said so before.
     */
    boolean restock(UUID id, Map<UUID, Integer> quantities, Instant now);

    void saveShipment(UUID id, Shipment shipment);

    void saveDecision(UUID id, String decision);
}
