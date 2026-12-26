package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ShopFollowerRepository;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcShopFollowerRepository implements ShopFollowerRepository {

    private final JdbcClient jdbcClient;

    public JdbcShopFollowerRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<FollowedShop> findShops(String customerKeycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT s.id, s.name, s.is_mall AS mall
                        FROM shop_followers f JOIN shops s ON s.id = f.shop_id
                        WHERE f.customer_keycloak_sub = :sub AND NOT s.seller_blocked
                        ORDER BY f.followed_at DESC, s.id
                        """)
                .param("sub", customerKeycloakSub)
                .query(FollowedShop.class)
                .list();
    }

    @Override
    public int count(String customerKeycloakSub) {
        return jdbcClient
                .sql("SELECT count(*) FROM shop_followers WHERE customer_keycloak_sub = :sub")
                .param("sub", customerKeycloakSub)
                .query(Integer.class)
                .single();
    }

    @Override
    public List<String> findFollowers(UUID shopId) {
        return jdbcClient
                .sql("SELECT customer_keycloak_sub FROM shop_followers WHERE shop_id = :shopId")
                .param("shopId", shopId)
                .query(String.class)
                .list();
    }

    @Override
    public boolean claimNews(UUID shopId, String kind, Instant now, Instant since) {
        return jdbcClient
                        .sql("""
                        INSERT INTO shop_news (shop_id, kind, sent_at)
                        VALUES (:shopId, :kind, :now)
                        ON CONFLICT (shop_id, kind) DO UPDATE SET sent_at = excluded.sent_at
                        WHERE shop_news.sent_at <= :since
                        """)
                        .param("shopId", shopId)
                        .param("kind", kind)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("since", JdbcTimestamps.toUtc(since))
                        .update()
                == 1;
    }

    @Override
    public void add(String customerKeycloakSub, UUID shopId, Instant now) {
        jdbcClient
                .sql("""
                        INSERT INTO shop_followers (customer_keycloak_sub, shop_id, followed_at)
                        VALUES (:sub, :shopId, :now)
                        ON CONFLICT DO NOTHING
                        """)
                .param("sub", customerKeycloakSub)
                .param("shopId", shopId)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    @Override
    public void remove(String customerKeycloakSub, UUID shopId) {
        jdbcClient
                .sql("DELETE FROM shop_followers WHERE customer_keycloak_sub = :sub AND shop_id = :shopId")
                .param("sub", customerKeycloakSub)
                .param("shopId", shopId)
                .update();
    }
}
