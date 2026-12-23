package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.OrderRepository;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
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

    private static final String SELECT = """
            SELECT o.id, o.checkout_id, o.customer_keycloak_sub, o.shop_id, o.shop_name, o.seller_keycloak_sub,
                   o.status, o.cancel_reason, o.refund_status, o.subtotal, o.shipping_fee,
                   o.product_discount, o.shipping_discount, o.total,
                   o.created_at, o.status_changed_at, c.recipient_name, c.recipient_phone, c.shipping_address
            FROM orders o JOIN checkouts c ON c.id = o.checkout_id
            """;
    private static final String FOR_CUSTOMER = "WHERE o.customer_keycloak_sub = :sub ";
    /** Sellers never see checkouts that were abandoned before payment. */
    private static final String FOR_SELLER = """
            WHERE o.seller_keycloak_sub = :sub
              AND (o.status IN ('PAID', 'SHIPPED', 'COMPLETED') OR o.refund_status IS NOT NULL)
            """;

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
                    SELECT o.subtotal - CASE WHEN c.by_shop THEN o.product_discount ELSE 0 END AS products,
                           o.shipping_fee - CASE WHEN c.by_shop THEN o.shipping_discount ELSE 0 END AS shipping
                    FROM orders o
                    CROSS JOIN LATERAL (
                        SELECT EXISTS (
                            SELECT 1 FROM checkout_coupons used JOIN coupons ON coupons.id = used.coupon_id
                            WHERE used.checkout_id = o.checkout_id AND coupons.issuer = 'SHOP'
                        ) AS by_shop
                    ) c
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
    public boolean transition(UUID id, OrderStatus from, OrderStatus to, Instant now) {
        return jdbcClient.sql("""
                        UPDATE orders SET status = :to, status_changed_at = :now, updated_at = :now
                        WHERE id = :id AND status = :from
                        """)
                .param("to", to.name())
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .param("from", from.name())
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
    public void updateRefundStatus(UUID id, RefundStatus status, Instant now) {
        jdbcClient.sql("""
                        UPDATE orders SET refund_status = :status, updated_at = :now
                        WHERE id = :id AND refund_status <> 'SUCCEEDED'
                        """)
                .param("status", status.name())
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update();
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
        return jdbcClient.sql(EARNINGS.formatted("o.seller_keycloak_sub = :sub AND o.status IN ('PAID', 'SHIPPED')"))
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

    /** Loads the items of all given orders with one query. */
    private List<Order> withItems(List<Order> orders) {
        if (orders.isEmpty()) {
            return orders;
        }
        Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
        jdbcClient.sql("""
                        SELECT order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                               unit_price, quantity, image_url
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
                                    rs.getString("image_url")));
                });
        return orders.stream()
                .map(order -> new Order(order.id(), order.checkoutId(), order.customerKeycloakSub(), order.shopId(),
                        order.shopName(), order.sellerKeycloakSub(), order.status(), order.cancelReason(),
                        order.refundStatus(), order.subtotal(), order.shippingFee(),
                        order.productDiscount(), order.shippingDiscount(), order.total(),
                        order.shippingAddress(), order.createdAt(), order.statusChangedAt(),
                        itemsByOrder.getOrDefault(order.id(), List.of())))
                .toList();
    }

    private Order mapOrder(ResultSet rs, int rowNum) throws SQLException {
        String cancelReason = rs.getString("cancel_reason");
        String refundStatus = rs.getString("refund_status");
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
                JdbcTimestamps.instant(rs, "created_at"),
                JdbcTimestamps.instant(rs, "status_changed_at"),
                List.of());
    }
}
