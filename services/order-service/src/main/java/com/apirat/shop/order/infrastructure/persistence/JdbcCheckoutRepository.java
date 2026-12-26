package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.CheckoutRepository;
import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Checkout;
import com.apirat.shop.order.domain.model.Gift;
import com.apirat.shop.order.domain.model.Order;
import com.apirat.shop.order.domain.model.OrderItem;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.ShippingAddress;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCheckoutRepository implements CheckoutRepository {

    private final JdbcClient jdbcClient;
    private final JdbcOrderRepository orderRepository;

    public JdbcCheckoutRepository(JdbcClient jdbcClient, JdbcOrderRepository orderRepository) {
        this.jdbcClient = jdbcClient;
        this.orderRepository = orderRepository;
    }

    @Override
    public boolean insert(Checkout checkout, String idempotencyKey, String requestFingerprint) {
        Gift gift = checkout.gift();
        boolean inserted = jdbcClient
                        .sql("""
                        INSERT INTO checkouts
                            (id, customer_keycloak_sub, idempotency_key, request_fingerprint, status,
                             merchandise_total, shipping_total, product_discount, shipping_discount, points_discount,
                             grand_total, recipient_name, recipient_phone, shipping_address, gift_message,
                             gift_hides_prices, cash_on_delivery, created_at, updated_at)
                        VALUES (:id, :sub, :key, :fingerprint, :status, :merchandise, :shipping, :productDiscount,
                                :shippingDiscount, :pointsDiscount, :grand, :recipientName, :phone, :address,
                                :giftMessage, :hidePrices, :cash, :now, :now)
                        ON CONFLICT (customer_keycloak_sub, idempotency_key) DO NOTHING
                        """)
                        .param("id", checkout.id())
                        .param("sub", checkout.customerKeycloakSub())
                        .param("key", idempotencyKey)
                        .param("fingerprint", requestFingerprint)
                        .param("status", checkout.status().name())
                        .param("merchandise", checkout.merchandiseTotal())
                        .param("shipping", checkout.shippingTotal())
                        .param("productDiscount", checkout.productDiscount())
                        .param("shippingDiscount", checkout.shippingDiscount())
                        .param("pointsDiscount", checkout.pointsDiscount())
                        .param("grand", checkout.grandTotal())
                        .param("recipientName", checkout.shippingAddress().recipientName())
                        .param("phone", checkout.shippingAddress().phone())
                        .param("address", checkout.shippingAddress().address())
                        .param("giftMessage", gift == null ? null : gift.message())
                        .param("hidePrices", gift != null && gift.hidePrices())
                        .param("cash", checkout.cashOnDelivery())
                        .param("now", JdbcTimestamps.toUtc(checkout.createdAt()))
                        .update()
                == 1;
        if (inserted) {
            checkout.orders().forEach(order -> insertOrder(checkout, order));
        }
        return inserted;
    }

    private void insertOrder(Checkout checkout, Order order) {
        jdbcClient
                .sql("""
                        INSERT INTO orders
                            (id, checkout_id, customer_keycloak_sub, shop_id, shop_name, seller_keycloak_sub, status,
                             subtotal, shipping_fee, product_discount, shipping_discount, points_discount, total, chosen_carrier,
                             weight_grams, ships_on, cash_on_delivery, created_at, updated_at, status_changed_at)
                        VALUES (:id, :checkoutId, :sub, :shopId, :shopName, :sellerSub, :status,
                                :subtotal, :shippingFee, :productDiscount, :shippingDiscount, :pointsDiscount, :total, :carrier,
                                :weightGrams, CAST(:shipsOn AS DATE), :cash, :now, :now, :now)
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
                .param("productDiscount", order.productDiscount())
                .param("shippingDiscount", order.shippingDiscount())
                .param("pointsDiscount", order.pointsDiscount())
                .param("total", order.total())
                .param("carrier", order.delivery().carrier().name())
                .param("weightGrams", order.delivery().weightGrams())
                .param("shipsOn", order.delivery().shipsOn())
                .param("cash", order.cash() != null)
                .param("now", JdbcTimestamps.toUtc(order.createdAt()))
                .update();
        for (int position = 0; position < order.items().size(); position++) {
            OrderItem item = order.items().get(position);
            jdbcClient
                    .sql("""
                            INSERT INTO order_items
                                (order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                                 unit_price, quantity, image_url, position, discount, bundle_id)
                            VALUES (:orderId, :variantId, :productId, :slug, :name, :options, :sku,
                                    :price, :quantity, :imageUrl, :position, :discount, :bundleId)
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
                    .param("imageUrl", item.imageUrl())
                    .param("position", position)
                    .param("discount", item.discount())
                    .param("bundleId", item.bundleId(), Types.OTHER)
                    .update();
        }
    }

    @Override
    public Optional<PlacedRequest> findByIdempotencyKey(String customerKeycloakSub, String idempotencyKey) {
        return jdbcClient
                .sql("""
                        SELECT id, request_fingerprint FROM checkouts
                        WHERE customer_keycloak_sub = :sub AND idempotency_key = :key
                        """)
                .param("sub", customerKeycloakSub)
                .param("key", idempotencyKey)
                .query((rs, rowNum) ->
                        new PlacedRequest(rs.getObject("id", UUID.class), rs.getString("request_fingerprint")))
                .optional();
    }

    @Override
    public Optional<Checkout> findById(UUID id) {
        List<Order> orders = orderRepository.findByCheckout(id);
        return jdbcClient
                .sql("""
                        SELECT id, customer_keycloak_sub, status, cancel_reason, merchandise_total, shipping_total,
                               product_discount, shipping_discount, points_discount, grand_total, recipient_name,
                               recipient_phone, shipping_address, gift_message, gift_hides_prices, cash_on_delivery,
                               payment_expires_at, created_at
                        FROM checkouts WHERE id = :id
                        """)
                .param("id", id)
                .query((rs, rowNum) -> mapCheckout(rs, orders))
                .optional();
    }

    @Override
    public boolean transition(UUID id, OrderStatus from, Transition to, Instant now) {
        boolean changed = jdbcClient
                        .sql("""
                        UPDATE checkouts
                        SET status = :to, cancel_reason = :reason, updated_at = :now,
                            payment_expires_at = COALESCE(:expiresAt, payment_expires_at)
                        WHERE id = :id AND status = :from
                        """)
                        .param("to", to.status().name())
                        .param(
                                "reason",
                                to.cancelReason() == null
                                        ? null
                                        : to.cancelReason().name())
                        .param(
                                "expiresAt",
                                to.paymentExpiresAt() == null ? null : JdbcTimestamps.toUtc(to.paymentExpiresAt()),
                                Types.TIMESTAMP_WITH_TIMEZONE)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .param("from", from.name())
                        .update()
                == 1;
        if (changed) {
            jdbcClient
                    .sql("""
                            UPDATE orders
                            SET status = :to, cancel_reason = :reason, status_changed_at = :now, updated_at = :now
                            WHERE checkout_id = :id
                            """)
                    .param("to", to.status().name())
                    .param(
                            "reason",
                            to.cancelReason() == null ? null : to.cancelReason().name())
                    .param("now", JdbcTimestamps.toUtc(now))
                    .param("id", id)
                    .update();
        }
        return changed;
    }

    @Override
    public List<UUID> findStockUndecided(Instant placedUntil, int limit) {
        return jdbcClient
                .sql("""
                        SELECT id FROM checkouts
                        WHERE status = 'PENDING_STOCK' AND created_at <= :until
                        ORDER BY created_at
                        LIMIT :limit
                        """)
                .param("until", JdbcTimestamps.toUtc(placedUntil))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    @Override
    public List<UUID> findPaymentExpired(Instant now, int limit) {
        return jdbcClient
                .sql("""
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

    private static Checkout mapCheckout(ResultSet rs, List<Order> orders) throws SQLException {
        String cancelReason = rs.getString("cancel_reason");
        String giftMessage = rs.getString("gift_message");
        OffsetDateTime expiresAt = rs.getObject("payment_expires_at", OffsetDateTime.class);
        return new Checkout(
                rs.getObject("id", UUID.class),
                rs.getString("customer_keycloak_sub"),
                OrderStatus.valueOf(rs.getString("status")),
                cancelReason == null ? null : CancelReason.valueOf(cancelReason),
                rs.getBigDecimal("merchandise_total"),
                rs.getBigDecimal("shipping_total"),
                rs.getBigDecimal("product_discount"),
                rs.getBigDecimal("shipping_discount"),
                rs.getBigDecimal("points_discount"),
                rs.getBigDecimal("grand_total"),
                new ShippingAddress(
                        rs.getString("recipient_name"),
                        rs.getString("recipient_phone"),
                        rs.getString("shipping_address")),
                giftMessage == null ? null : new Gift(giftMessage, rs.getBoolean("gift_hides_prices")),
                rs.getBoolean("cash_on_delivery"),
                expiresAt == null ? null : expiresAt.toInstant(),
                JdbcTimestamps.instant(rs, "created_at"),
                orders);
    }
}
