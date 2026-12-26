package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.ExchangeRepository;
import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcExchangeRepository implements ExchangeRepository {

    private final JdbcClient jdbcClient;

    public JdbcExchangeRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(UUID orderId, Exchange exchange) {
        return jdbcClient
                        .sql("""
                        INSERT INTO order_exchanges
                            (id, order_id, variant_id, replacement_variant_id, replacement_option_label,
                             replacement_sku, quantity, reason, status, requested_at)
                        VALUES (:id, :orderId, :variantId, :replacementId, :label, :sku, :quantity, :reason, :status,
                                :requestedAt)
                        ON CONFLICT (order_id) WHERE status <> 'SOLD_OUT' DO NOTHING
                        """)
                        .param("id", exchange.id())
                        .param("orderId", orderId)
                        .param("variantId", exchange.variantId())
                        .param("replacementId", exchange.replacementVariantId())
                        .param("label", exchange.replacementOptionLabel())
                        .param("sku", exchange.replacementSku())
                        .param("quantity", exchange.quantity())
                        .param("reason", exchange.reason())
                        .param("status", exchange.status().name())
                        .param("requestedAt", JdbcTimestamps.toUtc(exchange.requestedAt()))
                        .update()
                == 1;
    }

    @Override
    public void change(UUID exchangeId, Exchange.Status status, String refusal) {
        jdbcClient
                .sql("""
                        UPDATE order_exchanges SET status = :status, refusal = :refusal
                        WHERE id = :id AND status IN ('REQUESTED', 'ACCEPTED')
                        """)
                .param("status", status.name())
                .param("refusal", refusal)
                .param("id", exchangeId)
                .update();
    }

    @Override
    public void markReserved(UUID exchangeId) {
        jdbcClient
                .sql("UPDATE order_exchanges SET stock_reserved = TRUE WHERE id = :id")
                .param("id", exchangeId)
                .update();
    }

    @Override
    public void saveShipment(UUID exchangeId, Shipment shipment) {
        jdbcClient
                .sql("UPDATE order_exchanges SET carrier = :carrier, tracking_number = :trackingNumber WHERE id = :id")
                .param("carrier", shipment.carrier().name())
                .param("trackingNumber", shipment.trackingNumber())
                .param("id", exchangeId)
                .update();
    }

    @Override
    public boolean shipReplacement(UUID orderId, Shipment shipment, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE orders
                        SET status = 'SHIPPED', carrier = :carrier, tracking_number = :trackingNumber,
                            status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status = 'EXCHANGE_ACCEPTED'
                        """)
                        .param("carrier", shipment.carrier().name())
                        .param("trackingNumber", shipment.trackingNumber())
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", orderId)
                        .update()
                == 1;
    }
}
