package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.Delivery;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ParcelStep;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.ReturnItem;
import com.apirat.shop.order.domain.model.ReturnRequest;
import com.apirat.shop.order.domain.model.Shipment;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOrderRepository implements OrderRepository {

    private static final String SELECT = """
            SELECT o.id, o.checkout_id, o.customer_keycloak_sub, o.shop_id, o.shop_name, o.seller_keycloak_sub,
                   o.status, o.cancel_reason, o.refund_status, o.subtotal, o.shipping_fee,
                   o.product_discount, o.shipping_discount, o.total,
                   o.created_at, o.status_changed_at, c.recipient_name, c.recipient_phone, c.shipping_address,
                   o.chosen_carrier, o.weight_grams, o.carrier, o.tracking_number,
                   r.reason AS return_reason, r.refund_to_wallet, r.simulated_refund_outcome,
                   r.refusal, r.decision, r.requested_at, r.items_amount, r.refund_amount, r.restocked_at,
                   r.carrier AS return_carrier, r.tracking_number AS return_tracking_number,
                   sent.reached_at AS sent_progress, returned.reached_at AS return_progress
            FROM orders o JOIN checkouts c ON c.id = o.checkout_id LEFT JOIN order_returns r ON r.order_id = o.id
            LEFT JOIN parcels sent ON sent.order_id = o.id AND NOT sent.is_return
            LEFT JOIN parcels returned ON returned.order_id = o.id AND returned.is_return
            """;
    private static final String FOR_CUSTOMER = "WHERE o.customer_keycloak_sub = :sub ";
    /** Sellers never see checkouts that were abandoned before payment. */
    private static final String FOR_SELLER = """
            WHERE o.seller_keycloak_sub = :sub
              AND (o.status IN ('PAID', 'SHIPPED', 'RETURN_REQUESTED', 'RETURN_DISPUTED', 'COMPLETED')
                  OR o.refund_status IS NOT NULL)
            """;

    /**
     * For a query on orders o: {@code c.by_shop} tells whether the shop bears the discounts of the order,
     * {@code c.returned} is the price of what was returned, and {@code c.returned_discount} the discount on that.
     */
    static final String DISCOUNTS_AND_RETURNS = """
            CROSS JOIN LATERAL (
                SELECT EXISTS (
                    SELECT 1 FROM checkout_coupons used JOIN coupons ON coupons.id = used.coupon_id
                    WHERE used.checkout_id = o.checkout_id AND coupons.issuer = 'SHOP'
                ) AS by_shop, coalesce(max(r.items_amount), 0) AS returned,
                coalesce(max(r.items_amount - r.refund_amount), 0) AS returned_discount
                FROM order_returns r
                -- A return counts from the moment it is accepted
                WHERE r.order_id = o.id AND o.refund_status IS NOT NULL
            ) c
            """;

    /**
     * Needs {@link #DISCOUNTS_AND_RETURNS}: what the shop sold the products for. Not for orders that were returned as a
     * whole, whose refund includes the delivery.
     */
    static final String PRODUCTS_SOLD = """
            (o.subtotal - c.returned - CASE WHEN c.by_shop THEN o.product_discount - c.returned_discount ELSE 0 END)""";

    private static final String NUMBER = "AND starts_with(CAST(o.id AS TEXT), :number) ";
    /** A phone number is longer than the first part of an id, so it never looks like the beginning of one. */
    private static final String FOR_ADMIN = """
            WHERE (starts_with(CAST(o.id AS TEXT), :text) OR c.recipient_phone = :text)
            """;

    /**
     * The commission is a share of the price of the products, not of shipping. The shop bears the discount of its own
     * coupons; the platform bears that of the platform coupons. One checkout never has coupons of both.
     */
    private static final String EARNINGS = """
            SELECT coalesce(sum(products + shipping - commission), 0) AS seller_amount,
                   coalesce(sum(commission), 0) AS commission
            FROM (
                SELECT products, shipping, round(products * :rate, 2) AS commission
                FROM (
                    SELECT """ + PRODUCTS_SOLD + """
                           AS products,
                           o.shipping_fee - CASE WHEN c.by_shop THEN o.shipping_discount ELSE 0 END AS shipping
                    FROM orders o
                    """ + DISCOUNTS_AND_RETURNS + """
                    WHERE %s
                ) amounts
            ) with_commission
            """;

    private final JdbcClient jdbcClient;

    public JdbcOrderRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<Order> findById(UUID id) {
        return withItems(jdbcClient.sql(SELECT + "WHERE o.id = :id").param("id", id).query(this::mapOrder).list())
                .stream().findFirst();
    }

    List<Order> findByCheckout(UUID checkoutId) {
        return withItems(jdbcClient.sql(SELECT + "WHERE o.checkout_id = :id ORDER BY o.shop_name, o.id")
                .param("id", checkoutId)
                .query(this::mapOrder)
                .list());
    }

    @Override
    public OrderPage findForCustomer(String customerKeycloakSub, OrderFilter filter, int page, int size) {
        return findPage(FOR_CUSTOMER + NUMBER, params(customerKeycloakSub, filter), filter.statuses(), page, size);
    }

    @Override
    public OrderPage findForSeller(String sellerKeycloakSub, OrderFilter filter, int page, int size) {
        return findPage(FOR_SELLER + NUMBER, params(sellerKeycloakSub, filter), filter.statuses(), page, size);
    }

    @Override
    public OrderPage findAll(Set<OrderStatus> statuses, String numberOrPhone, int page, int size) {
        Map<String, Object> params = new HashMap<>();
        params.put("text", numberOrPhone == null ? "" : numberOrPhone);
        return findPage(FOR_ADMIN, params, statuses, page, size);
    }

    private static Map<String, Object> params(String keycloakSub, OrderFilter filter) {
        Map<String, Object> params = new HashMap<>();
        params.put("sub", keycloakSub);
        params.put("number", filter.number() == null ? "" : filter.number());
        return params;
    }

    /** Only fixed SQL fragments are concatenated; every user value is a bound parameter. */
    private OrderPage findPage(
            String condition, Map<String, Object> params, Set<OrderStatus> statuses, int page, int size) {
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
                        SELECT + where + "ORDER BY o.created_at DESC, o.id LIMIT :limit OFFSET :offset")
                .params(params)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(this::mapOrder)
                .list();
        return new OrderPage(withItems(orders), page, size, total);
    }

    @Override
    public OrderPage findDisputedReturns(int page, int size) {
        long total = jdbcClient.sql("SELECT count(*) FROM orders WHERE status = 'RETURN_DISPUTED'")
                .query(Long.class)
                .single();
        List<Order> orders = jdbcClient.sql(SELECT + """
                        WHERE o.status = 'RETURN_DISPUTED'
                        ORDER BY o.status_changed_at, o.id
                        LIMIT :limit OFFSET :offset
                        """)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(this::mapOrder)
                .list();
        return new OrderPage(withItems(orders), page, size, total);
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
    public boolean requestReturn(UUID id, ReturnRequest request) {
        if (!transition(id, Set.of(OrderStatus.SHIPPED), OrderStatus.RETURN_REQUESTED, request.requestedAt())) {
            return false;
        }
        jdbcClient.sql("""
                        INSERT INTO order_returns
                            (order_id, reason, refund_to_wallet, simulated_refund_outcome, requested_at, items_amount,
                             refund_amount)
                        VALUES (:id, :reason, :refundToWallet, :outcome, :requestedAt, :itemsAmount, :refundAmount)
                        """)
                .param("id", id)
                .param("reason", request.reason())
                .param("refundToWallet", request.refundToWallet())
                .param("outcome", request.simulatedRefundOutcome())
                .param("requestedAt", JdbcTimestamps.toUtc(request.requestedAt()))
                .param("itemsAmount", request.itemsAmount())
                .param("refundAmount", request.refundAmount())
                .update();
        request.items().forEach(item -> jdbcClient.sql("""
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
    public boolean refuseReturn(UUID id, String refusal, Instant now) {
        if (!transition(id, Set.of(OrderStatus.RETURN_REQUESTED), OrderStatus.RETURN_DISPUTED, now)) {
            return false;
        }
        jdbcClient.sql("UPDATE order_returns SET refusal = :refusal WHERE order_id = :id")
                .param("refusal", refusal)
                .param("id", id)
                .update();
        return true;
    }

    @Override
    public boolean acceptReturn(UUID id, OrderStatus from, Instant now) {
        return jdbcClient.sql("""
                        UPDATE orders
                        SET status = 'RETURNED', refund_status = 'PENDING', status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status = :from
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .param("from", from.name())
                .update() == 1;
    }

    @Override
    public boolean restock(UUID id, Map<UUID, Integer> quantities, Instant now) {
        if (jdbcClient.sql("UPDATE order_returns SET restocked_at = :now WHERE order_id = :id AND restocked_at IS NULL")
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update() == 0) {
            return false;
        }
        quantities.forEach((variantId, quantity) -> jdbcClient.sql("""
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
    public void saveReturnShipment(UUID id, Shipment shipment) {
        jdbcClient.sql("""
                        UPDATE order_returns SET carrier = :carrier, tracking_number = :trackingNumber
                        WHERE order_id = :id
                        """)
                .param("carrier", shipment.carrier().name())
                .param("trackingNumber", shipment.trackingNumber())
                .param("id", id)
                .update();
    }

    @Override
    public void saveReturnDecision(UUID id, String decision) {
        jdbcClient.sql("UPDATE order_returns SET decision = :decision WHERE order_id = :id")
                .param("decision", decision)
                .param("id", id)
                .update();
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
    public Earnings findEarnings(UUID orderId, BigDecimal commissionRate) {
        return jdbcClient.sql(EARNINGS.formatted("o.id = :id"))
                .param("id", orderId)
                .param("rate", commissionRate)
                .query(Earnings.class)
                .single();
    }

    @Override
    public Earnings sumPendingEarnings(String sellerKeycloakSub, BigDecimal commissionRate) {
        return jdbcClient.sql(EARNINGS.formatted("""
                        o.seller_keycloak_sub = :sub
                          AND o.status IN ('PAID', 'SHIPPED', 'RETURN_REQUESTED', 'RETURN_DISPUTED')
                        """))
                .param("sub", sellerKeycloakSub)
                .param("rate", commissionRate)
                .query(Earnings.class)
                .single();
    }

    @Override
    public List<UUID> findUnchangedSince(OrderStatus status, Instant changedUntil, int limit) {
        return jdbcClient.sql("""
                        SELECT id FROM orders
                        WHERE status = :status AND status_changed_at <= :until
                        ORDER BY status_changed_at
                        LIMIT :limit
                        """)
                .param("status", status.name())
                .param("until", JdbcTimestamps.toUtc(changedUntil))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    /** Loads the items of all given orders with one query, and what was returned of them with another. */
    private List<Order> withItems(List<Order> orders) {
        if (orders.isEmpty()) {
            return orders;
        }
        Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
        jdbcClient.sql("""
                        SELECT order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                               unit_price, quantity, image_url, discount, bundle_id
                        FROM order_items WHERE order_id IN (:ids)
                        ORDER BY position
                        """)
                .param("ids", orders.stream().map(Order::id).toList())
                .query(rs -> {
                    itemsByOrder.computeIfAbsent(rs.getObject("order_id", UUID.class), key -> new ArrayList<>())
                            .add(new OrderItem(
                                    rs.getObject("variant_id", UUID.class),
                                    rs.getObject("product_id", UUID.class),
                                    rs.getString("product_slug"),
                                    rs.getString("product_name"),
                                    rs.getString("option_label"),
                                    rs.getString("sku"),
                                    rs.getBigDecimal("unit_price"),
                                    rs.getInt("quantity"),
                                    rs.getString("image_url"),
                                    rs.getBigDecimal("discount"),
                                    rs.getObject("bundle_id", UUID.class)));
                });
        Map<UUID, List<ReturnItem>> returnsByOrder = new HashMap<>();
        List<UUID> withReturn = orders.stream().filter(order -> order.returnRequest() != null).map(Order::id).toList();
        if (!withReturn.isEmpty()) {
            jdbcClient.sql("""
                            SELECT order_id, variant_id, quantity, restocked FROM order_return_items
                            WHERE order_id IN (:ids)
                            """)
                    .param("ids", withReturn)
                    .query(rs -> {
                        returnsByOrder.computeIfAbsent(rs.getObject("order_id", UUID.class), key -> new ArrayList<>())
                                .add(new ReturnItem(
                                        rs.getObject("variant_id", UUID.class),
                                        rs.getInt("quantity"),
                                        rs.getInt("restocked")));
                    });
        }
        return orders.stream()
                .map(order -> order.withItems(
                        itemsByOrder.getOrDefault(order.id(), List.of()),
                        returnsByOrder.getOrDefault(order.id(), List.of())))
                .toList();
    }

    private static Shipment mapShipment(ResultSet rs, String carrier, String trackingNumber, String progress)
            throws SQLException {
        String name = rs.getString(carrier);
        if (name == null) {
            return null;
        }
        Array reachedAt = rs.getArray(progress);
        List<Shipment.Reached> reached = null;
        if (reachedAt != null) {
            Timestamp[] times = (Timestamp[]) reachedAt.getArray();
            reached = IntStream.range(0, times.length)
                    .mapToObj(step -> new Shipment.Reached(ParcelStep.values()[step], times[step].toInstant()))
                    .toList();
        }
        return new Shipment(Carrier.valueOf(name), rs.getString(trackingNumber), reached);
    }

    private Order mapOrder(ResultSet rs, int rowNum) throws SQLException {
        String cancelReason = rs.getString("cancel_reason");
        String refundStatus = rs.getString("refund_status");
        String chosenCarrier = rs.getString("chosen_carrier");
        String returnReason = rs.getString("return_reason");
        return new Order(
                rs.getObject("id", UUID.class),
                rs.getObject("checkout_id", UUID.class),
                rs.getString("customer_keycloak_sub"),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_name"),
                rs.getString("seller_keycloak_sub"),
                OrderStatus.valueOf(rs.getString("status")),
                cancelReason == null ? null : CancelReason.valueOf(cancelReason),
                refundStatus == null ? null : RefundStatus.valueOf(refundStatus),
                rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("shipping_fee"),
                rs.getBigDecimal("product_discount"),
                rs.getBigDecimal("shipping_discount"),
                rs.getBigDecimal("total"),
                new ShippingAddress(
                        rs.getString("recipient_name"),
                        rs.getString("recipient_phone"),
                        rs.getString("shipping_address")),
                chosenCarrier == null ? null
                        : new Delivery(Carrier.valueOf(chosenCarrier), rs.getInt("weight_grams")),
                mapShipment(rs, "carrier", "tracking_number", "sent_progress"),
                returnReason == null ? null : new ReturnRequest(
                        returnReason,
                        rs.getBoolean("refund_to_wallet"),
                        rs.getString("simulated_refund_outcome"),
                        rs.getString("refusal"),
                        rs.getString("decision"),
                        JdbcTimestamps.instant(rs, "requested_at"),
                        List.of(),
                        rs.getBigDecimal("items_amount"),
                        rs.getBigDecimal("refund_amount"),
                        rs.getObject("restocked_at") == null ? null : JdbcTimestamps.instant(rs, "restocked_at"),
                        mapShipment(rs, "return_carrier", "return_tracking_number", "return_progress")),
                JdbcTimestamps.instant(rs, "created_at"),
                JdbcTimestamps.instant(rs, "status_changed_at"),
                List.of());
    }
}
