package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.SalesReport;
import com.apirat.shop.order.domain.model.OrderStatus;
import com.apirat.shop.order.domain.model.RefundStatus;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSalesReport implements SalesReport {

    private static final String PLACED = """
            o.seller_keycloak_sub = :sub
              AND o.created_at >= CAST(:from AS TIMESTAMP) AT TIME ZONE :zone
              AND o.created_at < CAST(CAST(:to AS DATE) + 1 AS TIMESTAMP) AT TIME ZONE :zone
            """;

    private static final String SOLD =
            PLACED + " AND o.status NOT IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'CANCELLED', 'RETURNED')\n";

    private static final String INTEREST = """

            FROM (
                SELECT product_id, times AS carted, 0 AS bought FROM cart_additions
                WHERE seller_keycloak_sub = :sub AND day BETWEEN :from AND :to
                UNION ALL
                SELECT i.product_id, 0, count(DISTINCT o.id)
                FROM orders o JOIN order_items i ON i.order_id = o.id
                WHERE\s""" + SOLD + """
                GROUP BY i.product_id
            ) interest
            """;

    private final JdbcClient jdbcClient;

    public JdbcSalesReport(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Day> findDays(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone) {
        return query(
                        """
                SELECT days.day AS date, count(sold.id) AS orders, coalesce(sum(sold.sales), 0) AS sales
                FROM (
                    SELECT CAST(day AS DATE) AS day
                    FROM generate_series(CAST(:from AS TIMESTAMP), CAST(:to AS TIMESTAMP), INTERVAL '1 day') day
                ) days
                LEFT JOIN (
                    SELECT o.id, CAST(o.created_at AT TIME ZONE :zone AS DATE) AS day,
                    """ + JdbcSellerEarnings.PRODUCTS_SOLD + """
                           AS sales
                    FROM orders o
                    """ + JdbcSellerEarnings.DISCOUNTS_AND_RETURNS
                                + "WHERE " + SOLD + """
                ) sold ON sold.day = days.day
                GROUP BY days.day
                ORDER BY days.day
                """,
                        sellerKeycloakSub,
                        from,
                        to,
                        zone)
                .query(Day.class)
                .list();
    }

    @Override
    public List<ProductSales> findBestSellers(
            String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit) {
        return query("""
                SELECT i.product_id,
                       (array_agg(i.product_slug ORDER BY o.created_at DESC))[1] AS slug,
                       (array_agg(i.product_name ORDER BY o.created_at DESC))[1] AS name,
                       sum(i.quantity - coalesce(r.quantity, 0)) AS units
                FROM orders o JOIN order_items i ON i.order_id = o.id
                LEFT JOIN order_return_items r
                    ON r.order_id = o.id AND r.variant_id = i.variant_id AND o.refund_status IS NOT NULL
                WHERE\s""" + SOLD + """
                GROUP BY i.product_id
                HAVING sum(i.quantity - coalesce(r.quantity, 0)) > 0
                ORDER BY units DESC, i.product_id
                LIMIT :limit
                """, sellerKeycloakSub, from, to, zone)
                .param("limit", limit)
                .query(ProductSales.class)
                .list();
    }

    @Override
    public List<OrderRow> findOrders(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone, int limit) {
        return query(
                        """
                SELECT o.id, o.created_at, o.status, i.products, i.units, o.subtotal, o.product_discount, o.shipping_fee,
                       o.shipping_discount, c.by_shop AS discount_by_shop, o.points_discount, o.total,
                       CASE WHEN o.refund_status IS NOT NULL THEN coalesce(
                           (SELECT r.refund_amount FROM order_returns r WHERE r.order_id = o.id), o.total)
                       END AS refund, o.refund_status
                FROM orders o
                CROSS JOIN LATERAL (
                    SELECT string_agg(
                               concat(product_name, ' (' || nullif(option_label, '') || ')', ' x', quantity),
                               '; ' ORDER BY position) AS products,
                           sum(quantity) AS units
                    FROM order_items WHERE order_id = o.id
                ) i
                """ + JdbcSellerEarnings.DISCOUNTS_AND_RETURNS + "WHERE " + PLACED + """
                ORDER BY o.created_at, o.id
                LIMIT :limit
                """,
                        sellerKeycloakSub,
                        from,
                        to,
                        zone)
                .param("limit", limit)
                .query((rs, rowNum) -> new OrderRow(
                        rs.getObject("id", UUID.class),
                        JdbcTimestamps.instant(rs, "created_at"),
                        OrderStatus.valueOf(rs.getString("status")),
                        rs.getString("products"),
                        rs.getInt("units"),
                        rs.getBigDecimal("subtotal"),
                        rs.getBigDecimal("product_discount"),
                        rs.getBigDecimal("shipping_fee"),
                        rs.getBigDecimal("shipping_discount"),
                        rs.getBoolean("discount_by_shop"),
                        rs.getBigDecimal("points_discount"),
                        rs.getBigDecimal("total"),
                        rs.getBigDecimal("refund"),
                        rs.getString("refund_status") == null
                                ? null
                                : RefundStatus.valueOf(rs.getString("refund_status"))))
                .list();
    }

    @Override
    public List<ProductInterest> findInterest(
            String sellerKeycloakSub, Collection<UUID> productIds, LocalDate from, LocalDate to, ZoneId zone) {
        return query(
                        "SELECT product_id, sum(carted) AS carted, sum(bought) AS bought" + INTEREST + """
                WHERE product_id = ANY (:productIds)
                GROUP BY product_id
                """,
                        sellerKeycloakSub,
                        from,
                        to,
                        zone)
                .param("productIds", productIds.toArray(UUID[]::new))
                .query(ProductInterest.class)
                .list();
    }

    @Override
    public ProductInterest findTotalInterest(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone) {
        return query(
                        "SELECT CAST(NULL AS UUID) AS product_id, coalesce(sum(carted), 0) AS carted,"
                                + " coalesce(sum(bought), 0) AS bought" + INTEREST,
                        sellerKeycloakSub,
                        from,
                        to,
                        zone)
                .query(ProductInterest.class)
                .single();
    }

    @Override
    public int forgetAdditionsBefore(LocalDate day) {
        return jdbcClient
                .sql("DELETE FROM cart_additions WHERE day < :day")
                .param("day", day)
                .update();
    }

    private JdbcClient.StatementSpec query(
            String sql, String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbcClient
                .sql(sql)
                .param("sub", sellerKeycloakSub)
                .param("from", from)
                .param("to", to)
                .param("zone", zone.getId());
    }
}
