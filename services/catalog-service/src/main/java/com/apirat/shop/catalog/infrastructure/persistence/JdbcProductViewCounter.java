package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductViewCounter;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcProductViewCounter implements ProductViewCounter {

    private static final String OF_SELLER = """
            FROM product_views v JOIN products p ON p.id = v.product_id JOIN shops s ON s.id = p.shop_id
            WHERE s.owner_keycloak_sub = :sub AND v.day >= :from
            """;

    private final JdbcClient jdbcClient;

    public JdbcProductViewCounter(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void count(UUID productId, LocalDate day) {
        jdbcClient.sql("""
                        INSERT INTO product_views (product_id, day, views)
                        SELECT p.id, :day, 1 FROM products p JOIN shops s ON s.id = p.shop_id
                        WHERE p.id = :id AND p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden
                          AND NOT s.seller_blocked
                        ON CONFLICT (product_id, day) DO UPDATE SET views = product_views.views + 1
                        """)
                .param("id", productId)
                .param("day", day)
                .update();
    }

    @Override
    public long countAll(String sellerKeycloakSub, LocalDate from) {
        return jdbcClient.sql("SELECT coalesce(sum(v.views), 0) " + OF_SELLER)
                .param("sub", sellerKeycloakSub)
                .param("from", from)
                .query(Long.class)
                .single();
    }

    @Override
    public List<ViewedProduct> findMostViewed(String sellerKeycloakSub, LocalDate from, int limit) {
        return jdbcClient.sql("SELECT p.id AS product_id, p.slug, p.name, sum(v.views) AS views " + OF_SELLER + """
                          AND p.deleted_at IS NULL
                        GROUP BY p.id
                        ORDER BY views DESC, p.id
                        LIMIT :limit
                        """)
                .param("sub", sellerKeycloakSub)
                .param("from", from)
                .param("limit", limit)
                .query(ViewedProduct.class)
                .list();
    }
}
