package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.WishlistRepository;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcWishlistRepository implements WishlistRepository {

    private final JdbcClient jdbcClient;

    public JdbcWishlistRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<UUID> findProductIds(String customerKeycloakSub) {
        return jdbcClient.sql("SELECT product_id FROM wishlist_items WHERE customer_keycloak_sub = :sub")
                .param("sub", customerKeycloakSub)
                .query(UUID.class)
                .list();
    }

    @Override
    public void add(String customerKeycloakSub, UUID productId, Instant now) {
        jdbcClient.sql("""
                        INSERT INTO wishlist_items (customer_keycloak_sub, product_id, added_at)
                        VALUES (:sub, :productId, :now)
                        ON CONFLICT DO NOTHING
                        """)
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    @Override
    public void remove(String customerKeycloakSub, UUID productId) {
        jdbcClient.sql("DELETE FROM wishlist_items WHERE customer_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .update();
    }
}
