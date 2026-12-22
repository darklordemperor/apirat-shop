package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.BlockedSellers;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcBlockedSellers implements BlockedSellers {

    private final JdbcClient jdbcClient;

    public JdbcBlockedSellers(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void save(String keycloakSub, boolean blocked, Instant changedAt) {
        jdbcClient.sql("""
                        INSERT INTO user_block_states AS state (keycloak_sub, blocked, updated_at)
                        VALUES (:sub, :blocked, :changedAt)
                        ON CONFLICT (keycloak_sub) DO UPDATE
                            SET blocked = EXCLUDED.blocked, updated_at = EXCLUDED.updated_at
                            WHERE state.updated_at < EXCLUDED.updated_at
                        """)
                .param("sub", keycloakSub)
                .param("blocked", blocked)
                .param("changedAt", JdbcTimestamps.toUtc(changedAt))
                .update();
    }

    @Override
    public List<UUID> findUnpaidCheckouts(int limit) {
        return jdbcClient.sql("""
                        SELECT DISTINCT o.checkout_id
                        FROM user_block_states seller JOIN orders o ON o.seller_keycloak_sub = seller.keycloak_sub
                        WHERE seller.blocked AND o.status = 'PENDING_PAYMENT'
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    @Override
    public List<UUID> findPaidOrders(int limit) {
        return jdbcClient.sql("""
                        SELECT o.id
                        FROM user_block_states seller JOIN orders o ON o.seller_keycloak_sub = seller.keycloak_sub
                        WHERE seller.blocked AND o.status = 'PAID'
                        LIMIT :limit
                        """)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }
}
