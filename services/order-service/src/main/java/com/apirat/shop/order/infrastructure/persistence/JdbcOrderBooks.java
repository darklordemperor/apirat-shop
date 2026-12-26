package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.contracts.events.OrderBooksEvent;
import com.apirat.shop.order.application.port.OrderBooks;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcOrderBooks implements OrderBooks {

    private final JdbcClient jdbcClient;

    public JdbcOrderBooks(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean claim(LocalDate day, Instant now) {
        return jdbcClient
                        .sql("""
                        INSERT INTO book_statements (day, created_at) VALUES (:day, :now) ON CONFLICT (day) DO NOTHING
                        """)
                        .param("day", day)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .update()
                == 1;
    }

    @Override
    public List<UUID> findFinished(Instant since, Instant until) {
        return jdbcClient
                .sql("""
                        SELECT c.id FROM checkouts c JOIN orders o ON o.checkout_id = c.id
                        WHERE c.status IN ('PAID', 'CANCELLED')
                        GROUP BY c.id
                        HAVING greatest(c.updated_at, max(o.updated_at)) BETWEEN :since AND :until
                        """)
                .param("since", JdbcTimestamps.toUtc(since))
                .param("until", JdbcTimestamps.toUtc(until))
                .query(UUID.class)
                .list();
    }

    @Override
    public List<OrderBooksEvent.Checkout> read(List<UUID> checkoutIds) {
        Map<UUID, List<OrderBooksEvent.Item>> items = new HashMap<>();
        jdbcClient.sql("""
                        SELECT i.order_id, i.variant_id, i.quantity
                        FROM order_items i JOIN orders o ON o.id = i.order_id
                        WHERE o.checkout_id IN (:ids) ORDER BY i.order_id, i.variant_id
                        """).param("ids", checkoutIds).query(rs -> {
            items.computeIfAbsent(rs.getObject("order_id", UUID.class), id -> new ArrayList<>())
                    .add(new OrderBooksEvent.Item(rs.getObject("variant_id", UUID.class), rs.getInt("quantity")));
        });

        Map<UUID, List<OrderBooksEvent.Order>> orders = new HashMap<>();
        // A refund is owed from the moment an order has a status for it
        jdbcClient
                .sql("""
                        SELECT o.checkout_id, o.id, o.status = 'CANCELLED' AS cancelled,
                               coalesce(o.refund_status = 'SUCCEEDED', FALSE) AS refunded,
                               CASE WHEN o.refund_status IS NULL THEN NULL
                                    WHEN o.status = 'CANCELLED' THEN o.total
                                    ELSE (SELECT refund_amount FROM order_returns WHERE order_id = o.id)
                               END AS refund,
                               CASE WHEN o.status = 'COMPLETED' THEN
                               """ + JdbcSellerEarnings.PRODUCTS_SOLD + """
                                    + o.shipping_fee - CASE WHEN c.by_shop THEN o.shipping_discount ELSE 0 END
                               END AS sold
                        FROM orders o
                        """ + JdbcSellerEarnings.DISCOUNTS_AND_RETURNS + """
                        WHERE o.checkout_id IN (:ids) ORDER BY o.id
                        """)
                .param("ids", checkoutIds)
                .query(rs -> {
                    orders.computeIfAbsent(rs.getObject("checkout_id", UUID.class), id -> new ArrayList<>())
                            .add(order(rs, items));
                });

        return jdbcClient
                // Cash is collected for each parcel, and never for those that came back
                .sql("""
                        SELECT c.id,
                               CASE WHEN c.cash_on_delivery THEN cash.total IS NOT NULL ELSE c.status = 'PAID' END AS paid,
                               CASE WHEN c.cash_on_delivery THEN coalesce(cash.total, 0) ELSE c.grand_total END AS amount
                        FROM checkouts c
                        CROSS JOIN LATERAL (
                            SELECT sum(total) AS total FROM orders
                            WHERE checkout_id = c.id AND cash_collected_at IS NOT NULL
                        ) cash
                        WHERE c.id IN (:ids) ORDER BY c.id
                        """)
                .param("ids", checkoutIds)
                .query((rs, rowNum) -> {
                    UUID id = rs.getObject("id", UUID.class);
                    return new OrderBooksEvent.Checkout(
                            id, rs.getBoolean("paid"), rs.getBigDecimal("amount"), orders.getOrDefault(id, List.of()));
                })
                .list();
    }

    private static OrderBooksEvent.Order order(ResultSet rs, Map<UUID, List<OrderBooksEvent.Item>> items)
            throws SQLException {
        UUID id = rs.getObject("id", UUID.class);
        BigDecimal refund = rs.getBigDecimal("refund");
        return new OrderBooksEvent.Order(
                id,
                rs.getBoolean("cancelled"),
                refund,
                rs.getBoolean("refunded"),
                rs.getBigDecimal("sold"),
                items.getOrDefault(id, List.of()));
    }
}
