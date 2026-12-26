package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.domain.model.CancelReason;
import com.apirat.shop.order.domain.model.Carrier;
import com.apirat.shop.order.domain.model.Cash;
import com.apirat.shop.order.domain.model.Delivery;
import com.apirat.shop.order.domain.model.Exchange;
import com.apirat.shop.order.domain.model.Gift;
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
import java.sql.Array;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Reads orders with their items, parcels and return. Whoever looks for orders adds the condition to {@link #SELECT}. */
@Component
class OrderRows {

    static final String SELECT = """
            SELECT o.id, o.checkout_id, o.customer_keycloak_sub, o.shop_id, o.shop_name, o.seller_keycloak_sub,
                   o.status, o.cancel_reason, o.refund_status, o.subtotal, o.shipping_fee,
                   o.product_discount, o.shipping_discount, o.points_discount, o.total,
                   o.created_at, o.status_changed_at, c.recipient_name, c.recipient_phone, c.shipping_address,
                   o.chosen_carrier, o.weight_grams, o.ships_on, o.carrier, o.tracking_number,
                   r.reason AS return_reason, r.refund_to_wallet, r.simulated_refund_outcome,
                   r.refusal, r.decision, r.requested_at, r.items_amount, r.refund_amount, r.points_back,
                   r.restocked_at,
                   r.carrier AS return_carrier, r.tracking_number AS return_tracking_number,
                   c.gift_message, c.gift_hides_prices, o.cash_on_delivery, o.cash_collected_at,
                   x.id AS exchange_id, x.variant_id AS exchanged_variant_id, x.replacement_variant_id,
                   x.replacement_option_label, x.replacement_sku, x.quantity AS exchanged_quantity,
                   x.reason AS exchange_reason, x.status AS exchange_status, x.stock_reserved,
                   x.refusal AS exchange_refusal, x.requested_at AS exchange_requested_at,
                   x.carrier AS exchange_carrier, x.tracking_number AS exchange_tracking_number,
                   sent.reached_at AS sent_progress, returned.reached_at AS return_progress
            FROM orders o JOIN checkouts c ON c.id = o.checkout_id LEFT JOIN order_returns r ON r.order_id = o.id
            LEFT JOIN LATERAL (
                SELECT * FROM order_exchanges WHERE order_id = o.id ORDER BY requested_at DESC LIMIT 1
            ) x ON TRUE
            LEFT JOIN parcels sent ON sent.order_id = o.id AND NOT sent.is_return
            LEFT JOIN parcels returned ON returned.order_id = o.id AND returned.is_return
            """;

    private final JdbcClient jdbcClient;

    OrderRows(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    /** Loads the items of all given orders with one query, and what was returned of them with another. */
    List<Order> withItems(List<Order> orders) {
        if (orders.isEmpty()) {
            return orders;
        }
        Map<UUID, List<OrderItem>> itemsByOrder = new HashMap<>();
        jdbcClient
                .sql("""
                        SELECT order_id, variant_id, product_id, product_slug, product_name, option_label, sku,
                               unit_price, quantity, image_url, discount, bundle_id
                        FROM order_items WHERE order_id IN (:ids)
                        ORDER BY position
                        """)
                .param("ids", orders.stream().map(Order::id).toList())
                .query(rs -> {
                    itemsByOrder
                            .computeIfAbsent(rs.getObject("order_id", UUID.class), key -> new ArrayList<>())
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
        List<UUID> withReturn = orders.stream()
                .filter(order -> order.returnRequest() != null)
                .map(Order::id)
                .toList();
        if (!withReturn.isEmpty()) {
            jdbcClient.sql("""
                            SELECT order_id, variant_id, quantity, restocked FROM order_return_items
                            WHERE order_id IN (:ids)
                            """).param("ids", withReturn).query(rs -> {
                returnsByOrder
                        .computeIfAbsent(rs.getObject("order_id", UUID.class), key -> new ArrayList<>())
                        .add(new ReturnItem(
                                rs.getObject("variant_id", UUID.class), rs.getInt("quantity"), rs.getInt("restocked")));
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
        Array reachedAt = progress == null ? null : rs.getArray(progress);
        List<Shipment.Reached> reached = null;
        if (reachedAt != null) {
            Timestamp[] times = (Timestamp[]) reachedAt.getArray();
            reached = IntStream.range(0, times.length)
                    .mapToObj(step -> new Shipment.Reached(ParcelStep.values()[step], times[step].toInstant()))
                    .toList();
        }
        return new Shipment(Carrier.valueOf(name), rs.getString(trackingNumber), reached);
    }

    private static Exchange mapExchange(ResultSet rs) throws SQLException {
        UUID id = rs.getObject("exchange_id", UUID.class);
        if (id == null) {
            return null;
        }
        return new Exchange(
                id,
                rs.getObject("exchanged_variant_id", UUID.class),
                rs.getObject("replacement_variant_id", UUID.class),
                rs.getString("replacement_option_label"),
                rs.getString("replacement_sku"),
                rs.getInt("exchanged_quantity"),
                rs.getString("exchange_reason"),
                Exchange.Status.valueOf(rs.getString("exchange_status")),
                rs.getBoolean("stock_reserved"),
                rs.getString("exchange_refusal"),
                JdbcTimestamps.instant(rs, "exchange_requested_at"),
                mapShipment(rs, "exchange_carrier", "exchange_tracking_number", null));
    }

    private static Instant instantOrNull(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column) == null ? null : JdbcTimestamps.instant(rs, column);
    }

    Order mapOrder(ResultSet rs, int rowNum) throws SQLException {
        String cancelReason = rs.getString("cancel_reason");
        String refundStatus = rs.getString("refund_status");
        String chosenCarrier = rs.getString("chosen_carrier");
        String returnReason = rs.getString("return_reason");
        String giftMessage = rs.getString("gift_message");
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
                rs.getBigDecimal("points_discount"),
                rs.getBigDecimal("total"),
                new ShippingAddress(
                        rs.getString("recipient_name"),
                        rs.getString("recipient_phone"),
                        rs.getString("shipping_address")),
                chosenCarrier == null
                        ? null
                        : new Delivery(
                                Carrier.valueOf(chosenCarrier),
                                rs.getInt("weight_grams"),
                                rs.getObject("ships_on", LocalDate.class)),
                mapShipment(rs, "carrier", "tracking_number", "sent_progress"),
                returnReason == null
                        ? null
                        : new ReturnRequest(
                                returnReason,
                                rs.getBoolean("refund_to_wallet"),
                                rs.getString("simulated_refund_outcome"),
                                rs.getString("refusal"),
                                rs.getString("decision"),
                                JdbcTimestamps.instant(rs, "requested_at"),
                                List.of(),
                                rs.getBigDecimal("items_amount"),
                                rs.getBigDecimal("refund_amount"),
                                rs.getInt("points_back"),
                                rs.getObject("restocked_at") == null
                                        ? null
                                        : JdbcTimestamps.instant(rs, "restocked_at"),
                                mapShipment(rs, "return_carrier", "return_tracking_number", "return_progress")),
                mapExchange(rs),
                giftMessage == null ? null : new Gift(giftMessage, rs.getBoolean("gift_hides_prices")),
                rs.getBoolean("cash_on_delivery") ? new Cash(instantOrNull(rs, "cash_collected_at")) : null,
                JdbcTimestamps.instant(rs, "created_at"),
                JdbcTimestamps.instant(rs, "status_changed_at"),
                List.of());
    }
}
