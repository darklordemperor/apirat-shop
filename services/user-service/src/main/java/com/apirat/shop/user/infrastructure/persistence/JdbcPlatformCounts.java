package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.user.application.port.PlatformCounts;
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
                        SELECT count(*) FILTER (WHERE deleted_at IS NULL) AS users,
                               count(*) FILTER (WHERE deleted_at IS NULL AND created_at >= :since) AS new_users,
                               (SELECT count(*) FROM seller_applications WHERE status = 'PENDING') AS seller_applications
                        FROM users
                        """)
                .param("since", JdbcTimestamps.toUtc(newSince))
                .query(Counts.class)
                .single();
    }
}
