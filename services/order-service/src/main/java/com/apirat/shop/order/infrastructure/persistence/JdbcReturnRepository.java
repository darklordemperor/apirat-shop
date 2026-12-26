package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.application.port.OrderRepository.OrderPage;
import com.apirat.shop.order.application.port.ReturnRepository;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ReturnRequest;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcReturnRepository implements ReturnRepository {

    private final JdbcClient jdbcClient;
    private final OrderRepository orders;
    private final OrderRows rows;

    public JdbcReturnRepository(JdbcClient jdbcClient, OrderRepository orders, OrderRows rows) {
        this.jdbcClient = jdbcClient;
        this.orders = orders;
        this.rows = rows;
    }

    @Override
    public OrderPage findDisputed(int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) FROM orders WHERE status = 'RETURN_DISPUTED'")
                .query(Long.class)
                .single();
        List<Order> found = jdbcClient
                .sql(OrderRows.SELECT + """
                        WHERE o.status = 'RETURN_DISPUTED'
                        ORDER BY o.status_changed_at, o.id
                        LIMIT :limit OFFSET :offset
                        """)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(rows::mapOrder)
                .list();
        return new OrderPage(rows.withItems(found), page, size, total);
    }

    @Override
    public boolean request(UUID id, ReturnRequest request) {
        if (!orders.transition(id, Set.of(OrderStatus.SHIPPED), OrderStatus.RETURN_REQUESTED, request.requestedAt())) {
            return false;
        }
        jdbcClient
                .sql("""
                        INSERT INTO order_returns
                            (order_id, reason, refund_to_wallet, simulated_refund_outcome, requested_at, items_amount,
                             refund_amount, points_back)
                        VALUES (:id, :reason, :refundToWallet, :outcome, :requestedAt, :itemsAmount, :refundAmount,
                                :pointsBack)
                        """)
                .param("id", id)
                .param("reason", request.reason())
                .param("refundToWallet", request.refundToWallet())
                .param("outcome", request.simulatedRefundOutcome())
                .param("requestedAt", JdbcTimestamps.toUtc(request.requestedAt()))
                .param("itemsAmount", request.itemsAmount())
                .param("refundAmount", request.refundAmount())
                .param("pointsBack", request.pointsBack())
                .update();
        request.items()
                .forEach(item -> jdbcClient
                        .sql("""
                        INSERT INTO order_return_items (order_id, variant_id, quantity)
                        VALUES (:id, :variantId, :quantity)
                        """)
                        .param("id", id)
                        .param("variantId", item.variantId())
                        .param("quantity", item.quantity())
                        .update());
        return true;
    }

    @Override
    public boolean refuse(UUID id, String refusal, Instant now) {
        if (!orders.transition(id, Set.of(OrderStatus.RETURN_REQUESTED), OrderStatus.RETURN_DISPUTED, now)) {
            return false;
        }
        jdbcClient
                .sql("UPDATE order_returns SET refusal = :refusal WHERE order_id = :id")
                .param("refusal", refusal)
                .param("id", id)
                .update();
        return true;
    }

    @Override
    public boolean accept(UUID id, OrderStatus from, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE orders
                        SET status = 'RETURNED', refund_status = 'PENDING', status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status = :from
                        """)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .param("from", from.name())
                        .update()
                == 1;
    }

    @Override
    public boolean restock(UUID id, Map<UUID, Integer> quantities, Instant now) {
        if (jdbcClient
                        .sql(
                                "UPDATE order_returns SET restocked_at = :now WHERE order_id = :id AND restocked_at IS NULL")
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .update()
                == 0) {
            return false;
        }
        quantities.forEach((variantId, quantity) -> jdbcClient
                .sql("""
                        UPDATE order_return_items SET restocked = :quantity
                        WHERE order_id = :id AND variant_id = :variantId
                        """)
                .param("quantity", quantity)
                .param("id", id)
                .param("variantId", variantId)
                .update());
        return true;
    }

    @Override
    public void saveShipment(UUID id, Shipment shipment) {
        jdbcClient
                .sql("""
                        UPDATE order_returns SET carrier = :carrier, tracking_number = :trackingNumber
                        WHERE order_id = :id
                        """)
                .param("carrier", shipment.carrier().name())
                .param("trackingNumber", shipment.trackingNumber())
                .param("id", id)
                .update();
    }

    @Override
    public void saveDecision(UUID id, String decision) {
        jdbcClient
                .sql("UPDATE order_returns SET decision = :decision WHERE order_id = :id")
                .param("decision", decision)
                .param("id", id)
                .update();
    }
}
