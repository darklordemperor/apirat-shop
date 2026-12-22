package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.CheckoutRepository;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ShippingAddress;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCheckoutRepository implements CheckoutRepository {

    private static final String SELECT_ORDERS = """
            SELECT id, checkout_id, shop_id, shop_name, seller_keycloak_sub, status, subtotal, shipping_fee, total,
                   created_at
            FROM orders
            """;

    private final JdbcClient jdbcClient;

    public JdbcCheckoutRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(Checkout checkout, String idempotencyKey, String requestFingerprint) {
        boolean inserted = jdbcClient.sql("""
                        INSERT INTO checkouts
                            (id, customer_keycloak_sub, idempotency_key, request_fingerprint, status,
                             merchandise_total, shipping_total, grand_total,
                             recipient_name, recipient_phone, shipping_address, created_at, updated_at)
                        VALUES (:id, :sub, :key, :fingerprint, :status, :merchandise, :shipping, :grand,
                                :recipientName, :phone, :address, :now, :now)
                        ON CONFLICT (customer_keycloak_sub, idempotency_key) DO NOTHING
                        """)
                .param("id", checkout.id())
                .param("sub", checkout.customerKeycloakSub())
                .param("key", idempotencyKey)
                .param("fingerprint", requestFingerprint)
                .param("status", checkout.status().name())
                .param("merchandise", checkout.merchandiseTotal())
                .param("shipping", checkout.shippingTotal())
                .param("grand", checkout.grandTotal())
                .param("recipientName", checkout.shippingAddress().recipientName())
                .param("phone", checkout.shippingAddress().phone())
                .param("address", checkout.shippingAddress().address())
                .param("now", JdbcTimestamps.toUtc(checkout.createdAt()))
                .update() == 1;
        if (inserted) {
            checkout.orders().forEach(order -> insertOrder(checkout, order));
        }
        return inserted;
    }

    private void insertOrder(Checkout checkout, Order order) {
        jdbcClient.sql("""
                        INSERT INTO orders
                            (id, checkout_id, customer_keycloak_sub, shop_id, shop_name, seller_keycloak_sub, status,
                             subtotal, shipping_fee, total, created_at, updated_at)
                        VALUES (:id, :checkoutId, :sub, :shopId, :shopName, :sellerSub, :status,
                                :subtotal, :shippingFee, :total, :now, :now)
                        """)
                .param("id", order.id())
                .param("checkoutId", checkout.id())
                .param("sub", checkout.customerKeycloakSub())
                .param("shopId", order.shopId())
                .param("shopName", order.shopName())
                .param("sellerSub", order.sellerKeycloakSub())
                .param("status", order.status().name())
                .param("subtotal", order.subtotal())
                .param("shippingFee", order.shippingFee())
                .param("total", order.total())
                .param("now", JdbcTimestamps.toUtc(order.createdAt()))
                .update();
        for (int position = 0; position < order.items().size(); position++) {
            OrderItem item = order.items().get(position);
            jdbcClient.sql("""
                            INSERT INTO order_items
                                (order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                                 unit_price, quantity, position)
                            VALUES (:orderId, :variantId, :productId, :slug, :name, :options, :sku,
                                    :price, :quantity, :position)
                            """)
                    .param("orderId", order.id())
                    .param("variantId", item.variantId())
                    .param("productId", item.productId())
                    .param("slug", item.productSlug())
                    .param("name", item.productName())
                    .param("options", item.optionLabel())
                    .param("sku", item.sku())
                    .param("price", item.unitPrice())
                    .param("quantity", item.quantity())
                    .param("position", position)
                    .update();
        }
    }

    @Override
    public Optional<PlacedRequest> findByIdempotencyKey(String customerKeycloakSub, String idempotencyKey) {
        return jdbcClient.sql("""
                        SELECT id, request_fingerprint FROM checkouts
                        WHERE customer_keycloak_sub = :sub AND idempotency_key = :key
                        """)
                .param("sub", customerKeycloakSub)
                .param("key", idempotencyKey)
                .query((rs, rowNum) -> new PlacedRequest(
                        rs.getObject("id", UUID.class), rs.getString("request_fingerprint")))
                .optional();
    }

    @Override
    public Optional<Checkout> findById(UUID id) {
        List<Order> orders = withItems(jdbcClient.sql(SELECT_ORDERS + "WHERE checkout_id = :id ORDER BY shop_name, id")
                .param("id", id)
                .query(this::mapOrder)
                .list());
        return jdbcClient.sql("""
                        SELECT id, customer_keycloak_sub, status, cancel_reason, merchandise_total, shipping_total,
                               grand_total, recipient_name, recipient_phone, shipping_address, payment_expires_at,
                               created_at
                        FROM checkouts WHERE id = :id
                        """)
                .param("id", id)
                .query((rs, rowNum) -> mapCheckout(rs, orders))
                .optional();
    }

    @Override
    public boolean transition(UUID id, OrderStatus from, Transition to, Instant now) {
        boolean changed = jdbcClient.sql("""
                        UPDATE checkouts
                        SET status = :to, cancel_reason = :reason, updated_at = :now,
                            payment_expires_at = COALESCE(:expiresAt, payment_expires_at)
                        WHERE id = :id AND status = :from
                        """)
                .param("to", to.status().name())
                .param("reason", to.cancelReason() == null ? null : to.cancelReason().name())
                .param("expiresAt",
                        to.paymentExpiresAt() == null ? null : JdbcTimestamps.toUtc(to.paymentExpiresAt()),
                        Types.TIMESTAMP_WITH_TIMEZONE)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .param("from", from.name())
                .update() == 1;
        if (changed) {
            jdbcClient.sql("UPDATE orders SET status = :to, updated_at = :now WHERE checkout_id = :id")
                    .param("to", to.status().name())
                    .param("now", JdbcTimestamps.toUtc(now))
                    .param("id", id)
                    .update();
        }
        return changed;
    }

    @Override
    public List<UUID> findPaymentExpired(Instant now, int limit) {
        return jdbcClient.sql("""
                        SELECT id FROM checkouts
                        WHERE status = 'PENDING_PAYMENT' AND payment_expires_at <= :now
                        ORDER BY payment_expires_at
                        LIMIT :limit
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    @Override
    public OrderPage findOrders(String customerKeycloakSub, int page, int size) {
        long total = jdbcClient.sql("SELECT count(*) FROM orders WHERE customer_keycloak_sub = :sub")
                .param("sub", customerKeycloakSub)
                .query(Long.class)
                .single();
        List<Order> orders = jdbcClient.sql(SELECT_ORDERS + """
                        WHERE customer_keycloak_sub = :sub
                        ORDER BY created_at DESC, id
                        LIMIT :limit OFFSET :offset
                        """)
                .param("sub", customerKeycloakSub)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(this::mapOrder)
                .list();
        return new OrderPage(withItems(orders), page, size, total);
    }

    /** Loads the items of all given orders with one query. */
    private List<Order> withItems(List<Order> orders) {
        if (orders.isEmpty()) {
            return orders;
        }
        Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
        jdbcClient.sql("""
                        SELECT order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                               unit_price, quantity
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
                                    rs.getInt("quantity")));
                });
        return orders.stream()
                .map(order -> new Order(order.id(), order.checkoutId(), order.shopId(), order.shopName(),
                        order.sellerKeycloakSub(), order.status(), order.subtotal(), order.shippingFee(),
                        order.total(), order.createdAt(), itemsByOrder.getOrDefault(order.id(), List.of())))
                .toList();
    }

    private Order mapOrder(ResultSet rs, int rowNum) throws SQLException {
        return new Order(
                rs.getObject("id", UUID.class),
                rs.getObject("checkout_id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("shop_name"),
                rs.getString("seller_keycloak_sub"),
                OrderStatus.valueOf(rs.getString("status")),
                rs.getBigDecimal("subtotal"),
                rs.getBigDecimal("shipping_fee"),
                rs.getBigDecimal("total"),
                JdbcTimestamps.instant(rs, "created_at"),
                List.of());
    }

    private static Checkout mapCheckout(ResultSet rs, List<Order> orders) throws SQLException {
        String cancelReason = rs.getString("cancel_reason");
        OffsetDateTime expiresAt = rs.getObject("payment_expires_at", OffsetDateTime.class);
        return new Checkout(
                rs.getObject("id", UUID.class),
                rs.getString("customer_keycloak_sub"),
                OrderStatus.valueOf(rs.getString("status")),
                cancelReason == null ? null : CancelReason.valueOf(cancelReason),
                rs.getBigDecimal("merchandise_total"),
                rs.getBigDecimal("shipping_total"),
                rs.getBigDecimal("grand_total"),
                new ShippingAddress(
                        rs.getString("recipient_name"),
                        rs.getString("recipient_phone"),
                        rs.getString("shipping_address")),
                expiresAt == null ? null : expiresAt.toInstant(),
                JdbcTimestamps.instant(rs, "created_at"),
                orders);
    }
}
