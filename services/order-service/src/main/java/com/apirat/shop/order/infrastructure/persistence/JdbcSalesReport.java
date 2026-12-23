package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.SalesReport;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSalesReport implements SalesReport {

    private static final String SOLD = """
            o.seller_keycloak_sub = :sub
              AND o.status NOT IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'CANCELLED', 'RETURNED')
              AND o.created_at >= CAST(:from AS TIMESTAMP) AT TIME ZONE :zone
              AND o.created_at < CAST(CAST(:to AS DATE) + 1 AS TIMESTAMP) AT TIME ZONE :zone
            """;

    private final JdbcClient jdbcClient;

    public JdbcSalesReport(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Day> findDays(String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone) {
        return query("""
                SELECT days.day AS date, count(sold.id) AS orders, coalesce(sum(sold.sales), 0) AS sales
                FROM (
                    SELECT CAST(day AS DATE) AS day
                    FROM generate_series(CAST(:from AS TIMESTAMP), CAST(:to AS TIMESTAMP), INTERVAL '1 day') day
                ) days
                LEFT JOIN (
                    SELECT o.id, CAST(o.created_at AT TIME ZONE :zone AS DATE) AS day,
                    """ + JdbcOrderRepository.PRODUCTS_SOLD + """
                           AS sales
                    FROM orders o
                    """ + JdbcOrderRepository.DISCOUNTS_AND_RETURNS + "WHERE " + SOLD + """
                ) sold ON sold.day = days.day
                GROUP BY days.day
                ORDER BY days.day
                """, sellerKeycloakSub, from, to, zone)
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

    private JdbcClient.StatementSpec query(
            String sql, String sellerKeycloakSub, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbcClient.sql(sql)
                .param("sub", sellerKeycloakSub)
                .param("from", from)
                .param("to", to)
                .param("zone", zone.getId());
    }
}
