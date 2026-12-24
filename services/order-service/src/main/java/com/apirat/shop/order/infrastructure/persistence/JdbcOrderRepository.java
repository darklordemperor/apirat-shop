package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOrderRepository implements OrderRepository {

    private static final String FOR_CUSTOMER = "WHERE o.customer_keycloak_sub = :sub ";
    /** Sellers never see checkouts that were abandoned before payment. */
    private static final String FOR_SELLER = """
            WHERE o.seller_keycloak_sub = :sub
              AND (o.status IN ('PAID', 'SHIPPED', 'RETURN_REQUESTED', 'RETURN_DISPUTED', 'COMPLETED')
                  OR o.refund_status IS NOT NULL)
            """;

    private static final String NUMBER = "AND starts_with(CAST(o.id AS TEXT), :number) ";
    /** A phone number is longer than the first part of an id, so it never looks like the beginning of one. */
    private static final String FOR_ADMIN = """
            WHERE (starts_with(CAST(o.id AS TEXT), :text) OR c.recipient_phone = :text)
            """;

    private static final String NEWEST = "o.created_at DESC";
    /** As in OrderDeadlines. */
    private static final String MOST_URGENT = """
            greatest(o.status_changed_at, CAST(o.ships_on AS TIMESTAMP) AT TIME ZONE 'Asia/Bangkok')""";

    private final JdbcClient jdbcClient;
    private final OrderRows rows;

    public JdbcOrderRepository(JdbcClient jdbcClient, OrderRows rows) {
        this.jdbcClient = jdbcClient;
        this.rows = rows;
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return rows.withItems(jdbcClient.sql(OrderRows.SELECT + "WHERE o.id = :id").param("id", id).query(rows::mapOrder).list())
                .stream().findFirst();
    }

    List<Order> findByCheckout(UUID checkoutId) {
        return rows.withItems(jdbcClient.sql(OrderRows.SELECT + "WHERE o.checkout_id = :id ORDER BY o.shop_name, o.ships_on NULLS FIRST, o.id")
                .param("id", checkoutId)
                .query(rows::mapOrder)
                .list());
    }

    @Override
    public OrderPage findForCustomer(String customerKeycloakSub, OrderFilter filter, int page, int size) {
        return findPage(FOR_CUSTOMER + NUMBER, params(customerKeycloakSub, filter), filter.statuses(), NEWEST, page, size);
    }

    @Override
    public OrderPage findForSeller(String sellerKeycloakSub, OrderFilter filter, int page, int size) {
        return findPage(FOR_SELLER + NUMBER, params(sellerKeycloakSub, filter), filter.statuses(), NEWEST, page, size);
    }

    @Override
    public OrderPage findToShip(String sellerKeycloakSub, int limit) {
        Map<String, Object> params = new HashMap<>();
        params.put("sub", sellerKeycloakSub);
        return findPage(FOR_SELLER, params, Set.of(OrderStatus.PAID), MOST_URGENT, 0, limit);
    }

    @Override
    public OrderPage findAll(Set<OrderStatus> statuses, String numberOrPhone, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        params.put("text", numberOrPhone == null ? "" : numberOrPhone);
        return findPage(FOR_ADMIN, params, statuses, NEWEST, page, size);
    }

    private static Map<String, Object> params(String keycloakSub, OrderFilter filter) {
        Map<String, Object> params = new HashMap<>();
        params.put("sub", keycloakSub);
        params.put("number", filter.number() == null ? "" : filter.number());
        return params;
    }

    /** Only fixed SQL fragments are concatenated; every user value is a bound parameter. */
    private OrderPage findPage(
            String condition, Map<String, Object> params, Set<OrderStatus> statuses, String orderBy, int page,
            int size) {
        String where = condition;
        if (!statuses.isEmpty()) {
            where += "AND o.status IN (:statuses) ";
            params.put("statuses", statuses.stream().map(OrderStatus::name).toList());
        }
        long total = jdbcClient.sql("SELECT count(*) FROM orders o JOIN checkouts c ON c.id = o.checkout_id " + where)
                .params(params)
                .query(Long.class)
                .single();
        List<Order> orders = jdbcClient.sql(
                        OrderRows.SELECT + where + "ORDER BY " + orderBy + ", o.id LIMIT :limit OFFSET :offset")
                .params(params)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(rows::mapOrder)
                .list();
        return new OrderPage(rows.withItems(orders), page, size, total);
    }

    @Override
    public boolean transition(UUID id, Set<OrderStatus> from, OrderStatus to, Instant now) {
        return jdbcClient.sql("""
                        UPDATE orders SET status = :to, status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status IN (:from)
                        """)
                .param("to", to.name())
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .param("from", from.stream().map(OrderStatus::name).toList())
                .update() == 1;
    }

    @Override
    public boolean ship(UUID id, Shipment shipment, Instant now) {
        return updateShipment(id, shipment, now, "status = 'SHIPPED', status_changed_at = :now,", OrderStatus.PAID);
    }

    @Override
    public boolean correctShipment(UUID id, Shipment shipment, Instant now) {
        return updateShipment(id, shipment, now, "", OrderStatus.SHIPPED);
    }

    private boolean updateShipment(UUID id, Shipment shipment, Instant now, String alsoSet, OrderStatus expected) {
        return jdbcClient.sql("""
                        UPDATE orders SET %s carrier = :carrier, tracking_number = :trackingNumber, updated_at = :now
                        WHERE id = :id AND status = :expected
                        """.formatted(alsoSet))
                .param("carrier", shipment.carrier().name())
                .param("trackingNumber", shipment.trackingNumber())
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .param("expected", expected.name())
                .update() == 1;
    }

    @Override
    public boolean cancelPaid(UUID id, CancelReason reason, Instant now) {
        return jdbcClient.sql("""
                        UPDATE orders
                        SET status = 'CANCELLED', cancel_reason = :reason, refund_status = 'PENDING',
                            status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status = 'PAID'
                        """)
                .param("reason", reason.name())
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update() == 1;
    }

    @Override
    public boolean updateRefundStatus(UUID id, RefundStatus status, Instant now) {
        return jdbcClient.sql("""
                        UPDATE orders SET refund_status = :status, updated_at = :now
                        WHERE id = :id AND refund_status <> 'SUCCEEDED'
                        """)
                .param("status", status.name())
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update() == 1;
    }

    @Override
    public int countOpen(String customerKeycloakSub) {
        return jdbcClient.sql("SELECT count(*) FROM orders o WHERE o.customer_keycloak_sub = :sub AND "
                        + JdbcPersonalData.OPEN)
                .param("sub", customerKeycloakSub)
                .query(Integer.class)
                .single();
    }

    @Override
    public List<UUID> findUnchangedSince(OrderStatus status, Instant changedUntil, int limit) {
        return jdbcClient.sql("""
                        SELECT id FROM orders
                        WHERE status = :status AND status_changed_at <= :until
                          -- As in OrderDeadlines: the shop does not have a pre-order before that day
                          AND (status <> 'PAID' OR ships_on IS NULL
                               OR CAST(ships_on AS TIMESTAMP) AT TIME ZONE 'Asia/Bangkok' <= :until)
                        ORDER BY status_changed_at
                        LIMIT :limit
                        """)
                .param("status", status.name())
                .param("until", JdbcTimestamps.toUtc(changedUntil))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }
}
