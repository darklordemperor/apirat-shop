package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.PlatformReport;
import com.apirat.shop.order.application.port.SalesReport.Day;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPlatformReport implements PlatformReport {

    private static final String SOLD =
            """
            (
                SELECT o.id, o.shop_id, o.shop_name, o.created_at,
                       CAST(o.created_at AT TIME ZONE :zone AS DATE) AS day,
                """ + JdbcSellerEarnings.PRODUCTS_SOLD + """
                       AS sales
                FROM orders o
                """ + JdbcSellerEarnings.DISCOUNTS_AND_RETURNS + """
                WHERE o.created_at >= CAST(:from AS TIMESTAMP) AT TIME ZONE :zone
                  AND o.created_at < CAST(CAST(:to AS DATE) + 1 AS TIMESTAMP) AT TIME ZONE :zone
                  AND o.status NOT IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'CANCELLED', 'RETURNED')
            ) sold
            """;

    private final JdbcClient jdbcClient;

    public JdbcPlatformReport(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Day> findDays(LocalDate from, LocalDate to, ZoneId zone) {
        return query("""
                SELECT days.day AS date, count(sold.id) AS orders, coalesce(sum(sold.sales), 0) AS sales
                FROM (
                    SELECT CAST(day AS DATE) AS day
                    FROM generate_series(CAST(:from AS TIMESTAMP), CAST(:to AS TIMESTAMP), INTERVAL '1 day') day
                ) days
                LEFT JOIN\s""" + SOLD + """
                ON sold.day = days.day
                GROUP BY days.day
                ORDER BY days.day
                """, from, to, zone).query(Day.class).list();
    }

    @Override
    public List<ShopSales> findBestShops(LocalDate from, LocalDate to, ZoneId zone, int limit) {
        return query("""
                SELECT shop_id, (array_agg(shop_name ORDER BY created_at DESC))[1] AS name,
                       count(*) AS orders, sum(sales) AS sales
                FROM\s""" + SOLD + """
                GROUP BY shop_id
                HAVING sum(sales) > 0
                ORDER BY sum(sales) DESC, shop_id
                LIMIT :limit
                """, from, to, zone)
                .param("limit", limit)
                .query(ShopSales.class)
                .list();
    }

    @Override
    public int countDisputedReturns() {
        return jdbcClient
                .sql("SELECT count(*) FROM orders WHERE status = 'RETURN_DISPUTED'")
                .query(Integer.class)
                .single();
    }

    private JdbcClient.StatementSpec query(String sql, LocalDate from, LocalDate to, ZoneId zone) {
        return jdbcClient.sql(sql).param("from", from).param("to", to).param("zone", zone.getId());
    }
}
