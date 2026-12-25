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
        return jdbcClient
                .sql("SELECT product_id FROM wishlist_items WHERE customer_keycloak_sub = :sub")
                .param("sub", customerKeycloakSub)
                .query(UUID.class)
                .list();
    }

    @Override
    public List<String> findCustomers(UUID productId) {
        return jdbcClient
                .sql("SELECT customer_keycloak_sub FROM wishlist_items WHERE product_id = :productId")
                .param("productId", productId)
                .query(String.class)
                .list();
    }

    @Override
    public boolean claimNews(UUID productId, String kind, Instant now, Instant since) {
        return jdbcClient
                        .sql("""
                        INSERT INTO wishlist_news (product_id, kind, sent_at)
                        VALUES (:productId, :kind, :now)
                        ON CONFLICT (product_id, kind) DO UPDATE SET sent_at = excluded.sent_at
                        WHERE wishlist_news.sent_at <= :since
                        """)
                        .param("productId", productId)
                        .param("kind", kind)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("since", JdbcTimestamps.toUtc(since))
                        .update()
                == 1;
    }

    @Override
    public void add(String customerKeycloakSub, UUID productId, Instant now) {
        jdbcClient
                .sql("""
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
        jdbcClient
                .sql("DELETE FROM wishlist_items WHERE customer_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .update();
    }
}
