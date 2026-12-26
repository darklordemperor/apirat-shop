package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.PlatformCounts;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPlatformCounts implements PlatformCounts {

    private final JdbcClient jdbcClient;

    public JdbcPlatformCounts(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Counts count(Instant newSince) {
        return jdbcClient
                .sql("""
                        SELECT (SELECT count(*) FROM shops WHERE NOT seller_blocked) AS shops,
                               (SELECT count(*) FROM shops WHERE created_at >= :since) AS new_shops,
                               (SELECT count(*) FROM products p JOIN shops s ON s.id = p.shop_id
                                WHERE p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden AND NOT s.seller_blocked)
                                   AS products,
                               (SELECT count(*) FROM mall_applications WHERE status = 'PENDING') AS mall_applications,
                               (SELECT count(*) FROM (SELECT 1\s""" + JdbcContentReportRepository.OPEN + """
                               ) open) AS content_reports,
                               (SELECT count(*) FROM chat_reports WHERE status = 'OPEN') AS chat_reports
                        """)
                .param("since", JdbcTimestamps.toUtc(newSince))
                .query(Counts.class)
                .single();
    }
}
