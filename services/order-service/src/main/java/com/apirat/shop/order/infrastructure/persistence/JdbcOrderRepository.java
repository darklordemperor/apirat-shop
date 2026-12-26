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
import java.util.regex.Pattern;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOrderRepository implements OrderRepository {

    private static final String FOR_CUSTOMER = "WHERE o.customer_keycloak_sub = :sub ";
    /** Sellers never see checkouts that were abandoned before payment. */
    private static final String FOR_SELLER = """
            WHERE o.seller_keycloak_sub = :sub
              AND (o.status IN ('PAID', 'SHIPPED', 'EXCHANGE_REQUESTED', 'EXCHANGE_ACCEPTED', 'RETURN_REQUESTED',
                                'RETURN_DISPUTED', 'COMPLETED')
                  OR o.refund_status IS NOT NULL
                  OR (o.cash_on_delivery AND EXISTS (
                      SELECT 1 FROM checkouts WHERE id = o.checkout_id AND status = 'PAID')))
            """;

    private static final String NUMBER = "AND o.id BETWEEN :firstId AND :lastId ";
    /** Two searches, because PostgreSQL would read every order for one with an OR over two tables. */
    private static final String FOR_ADMIN = """
            WHERE o.id IN (
                SELECT id FROM orders WHERE id BETWEEN :firstId AND :lastId
                UNION ALL
                SELECT found.id FROM checkouts JOIN orders found ON found.checkout_id = checkouts.id
                WHERE checkouts.recipient_phone = :phone)
            """;

    private static final String ANY_ID = "00000000-0000-0000-0000-000000000000";
    private static final Pattern ID = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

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
        return rows
                .withItems(jdbcClient
                        .sql(OrderRows.SELECT + "WHERE o.id = :id")
                        .param("id", id)
                        .query(rows::mapOrder)
                        .list())
                .stream()
                .findFirst();
    }

    List<Order> findByCheckout(UUID checkoutId) {
        return rows.withItems(jdbcClient
                .sql(OrderRows.SELECT + "WHERE o.checkout_id = :id ORDER BY o.shop_name, o.ships_on NULLS FIRST, o.id")
                .param("id", checkoutId)
                .query(rows::mapOrder)
                .list());
    }

    @Override
    public OrderPage findForCustomer(String customerKeycloakSub, OrderFilter filter, int page, int size) {
        return findPage(FOR_CUSTOMER, params(customerKeycloakSub), filter, NEWEST, page, size);
    }

    @Override
    public OrderPage findForSeller(String sellerKeycloakSub, OrderFilter filter, int page, int size) {
        return findPage(FOR_SELLER, params(sellerKeycloakSub), filter, NEWEST, page, size);
    }

    @Override
    public OrderPage findToShip(String sellerKeycloakSub, int limit) {
        return findPage(
                FOR_SELLER,
                params(sellerKeycloakSub),
                new OrderFilter(Set.of(OrderStatus.PAID), null),
                MOST_URGENT,
                0,
                limit);
    }

    @Override
    public OrderPage findAll(Set<OrderStatus> statuses, String numberOrPhone, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        OrderFilter filter = new OrderFilter(statuses, null);
        if (numberOrPhone == null || numberOrPhone.isEmpty()) {
            return findPage("WHERE TRUE ", params, filter, NEWEST, page, size);
        }
        params.put("phone", numberOrPhone);
        putIds(params, numberOrPhone);
        return findPage(FOR_ADMIN, params, filter, NEWEST, page, size);
    }

    private static Map<String, Object> params(String keycloakSub) {
        Map<String, Object> params = new HashMap<>();
        params.put("sub", keycloakSub);
        return params;
    }

    /** The ids that begin with the number lie between two others, which the primary key finds at once. */
    private static void putIds(Map<String, Object> params, String number) {
        String first = number + ANY_ID.substring(Math.min(number.length(), ANY_ID.length()));
        boolean possible = ID.matcher(first).matches();
        String rest = first.substring(Math.min(number.length(), first.length())).replace('0', 'f');
        // Nothing lies between two ids in the wrong order
        params.put("firstId", UUID.fromString(possible ? first : ANY_ID.replace('0', 'f')));
        params.put("lastId", UUID.fromString(possible ? number + rest : ANY_ID));
    }

    /** Only fixed SQL fragments are concatenated; every user value is a bound parameter. */
    private OrderPage findPage(
            String condition, Map<String, Object> params, OrderFilter filter, String orderBy, int page, int size) {
        String where = condition;
        if (filter.number() != null) {
            where += NUMBER;
            putIds(params, filter.number());
        }
        if (!filter.statuses().isEmpty()) {
            where += "AND o.status IN (:statuses) ";
            params.put(
                    "statuses",
                    filter.statuses().stream().map(OrderStatus::name).toList());
        }
        long total = jdbcClient
                .sql("SELECT count(*) FROM orders o " + where)
                .params(params)
                .query(Long.class)
                .single();
        String inOrder = "ORDER BY " + orderBy + ", o.id";
        // The page is cut first. Otherwise everything about the orders of all pages before it is read, too
        List<Order> orders = jdbcClient
                .sql(OrderRows.SELECT + "WHERE o.id IN (SELECT o.id FROM orders o " + where + inOrder
                        + " LIMIT :limit OFFSET :offset) " + inOrder)
                .params(params)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(rows::mapOrder)
                .list();
        return new OrderPage(rows.withItems(orders), page, size, total);
    }

    @Override
    public boolean transition(UUID id, Set<OrderStatus> from, OrderStatus to, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE orders SET status = :to, status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status IN (:from)
                        """)
                        .param("to", to.name())
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .param("from", from.stream().map(OrderStatus::name).toList())
                        .update()
                == 1;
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
        return jdbcClient
                        .sql("""
                        UPDATE orders SET %s carrier = :carrier, tracking_number = :trackingNumber, updated_at = :now
                        WHERE id = :id AND status = :expected
                        """.formatted(alsoSet))
                        .param("carrier", shipment.carrier().name())
                        .param("trackingNumber", shipment.trackingNumber())
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .param("expected", expected.name())
                        .update()
                == 1;
    }

    @Override
    public boolean cancelPaid(UUID id, CancelReason reason, Instant now) {
        return cancel(id, reason, "status = 'PAID'", now);
    }

    @Override
    public boolean cancelNotAccepted(UUID id, Instant now) {
        return cancel(
                id,
                CancelReason.NOT_ACCEPTED,
                "status = 'SHIPPED' AND cash_on_delivery AND cash_collected_at IS NULL",
                now);
    }

    private boolean cancel(UUID id, CancelReason reason, String condition, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE orders
                        SET status = 'CANCELLED', cancel_reason = :reason,
                            refund_status = CASE WHEN cash_on_delivery THEN NULL ELSE 'PENDING' END,
                            status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND\s""" + condition)
                        .param("reason", reason.name())
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public boolean collectCash(UUID id, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE orders SET cash_collected_at = :now, updated_at = :now
                        WHERE id = :id AND cash_on_delivery AND cash_collected_at IS NULL AND status <> 'CANCELLED'
                        """)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public int countNotAccepted(String customerKeycloakSub, Instant since) {
        return jdbcClient
                .sql("""
                        SELECT count(*) FROM orders
                        WHERE customer_keycloak_sub = :sub AND cancel_reason = 'NOT_ACCEPTED'
                          AND status_changed_at >= :since
                        """)
                .param("sub", customerKeycloakSub)
                .param("since", JdbcTimestamps.toUtc(since))
                .query(Integer.class)
                .single();
    }

    @Override
    public boolean updateRefundStatus(UUID id, RefundStatus status, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE orders SET refund_status = :status, updated_at = :now
                        WHERE id = :id AND refund_status <> 'SUCCEEDED'
                        """)
                        .param("status", status.name())
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public int countOpen(String customerKeycloakSub) {
        return jdbcClient
                .sql("SELECT count(*) FROM orders o WHERE o.customer_keycloak_sub = :sub AND " + JdbcPersonalData.OPEN)
                .param("sub", customerKeycloakSub)
                .query(Integer.class)
                .single();
    }

    @Override
    public List<UUID> findUnchangedSince(OrderStatus status, Instant changedUntil, int limit) {
        return jdbcClient
                .sql("""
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
