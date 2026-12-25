package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.RecommendationReader;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRecommendationReader implements RecommendationReader {

    /** Enough to see a pattern; a popular product has far more. */
    private static final int CUSTOMERS_COMPARED = 500;
    /** One customer alone is no pattern, and nobody should see what a single person bought. */
    private static final int MIN_BUYERS = 2;

    private static final String OFFERED = """
            p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden AND NOT s.seller_blocked AND p.in_stock
            """;

    private final JdbcClient jdbcClient;

    public JdbcRecommendationReader(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<UUID> findSimilar(UUID productId, int limit) {
        return jdbcClient
                .sql("""
                        WITH customers AS (
                            SELECT customer_keycloak_sub FROM purchases
                            WHERE product_id = :productId ORDER BY completed_at DESC LIMIT :compared
                        ), also_bought AS (
                            SELECT product_id, count(*) AS buyers
                            FROM purchases JOIN customers USING (customer_keycloak_sub)
                            GROUP BY product_id HAVING count(*) >= :minBuyers
                        )
                        SELECT p.id
                        FROM products p JOIN shops s ON s.id = p.shop_id LEFT JOIN also_bought b ON b.product_id = p.id
                        WHERE p.id <> :productId
                          AND (b.buyers IS NOT NULL
                               OR p.category_id = (SELECT category_id FROM products WHERE id = :productId))
                          AND
                        """ + OFFERED + """
                        ORDER BY coalesce(b.buyers, 0) DESC, p.rating_sum DESC, p.created_at DESC, p.id
                        LIMIT :limit
                        """)
                .param("productId", productId)
                .param("compared", CUSTOMERS_COMPARED)
                .param("minBuyers", MIN_BUYERS)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    @Override
    public List<UUID> findFor(String customerKeycloakSub, int limit) {
        return jdbcClient
                .sql("""
                        WITH known AS (
                            SELECT product_id FROM purchases WHERE customer_keycloak_sub = :sub
                            UNION SELECT product_id FROM wishlist_items WHERE customer_keycloak_sub = :sub
                        ), customers AS (
                            SELECT o.customer_keycloak_sub
                            FROM purchases o JOIN known USING (product_id)
                            WHERE o.customer_keycloak_sub <> :sub
                            GROUP BY o.customer_keycloak_sub
                            ORDER BY count(*) DESC, max(o.completed_at) DESC LIMIT :compared
                        ), also_bought AS (
                            SELECT product_id, count(*) AS buyers
                            FROM purchases JOIN customers USING (customer_keycloak_sub)
                            GROUP BY product_id HAVING count(*) >= :minBuyers
                        ), liked_categories AS (
                            SELECT DISTINCT p.category_id FROM products p JOIN known ON known.product_id = p.id
                        ), followed AS (
                            SELECT shop_id FROM shop_followers WHERE customer_keycloak_sub = :sub
                        ), candidates AS (
                            SELECT p.id, p.rating_sum, p.created_at, coalesce(b.buyers, 0) AS buyers,
                                   CASE WHEN p.category_id IN (SELECT category_id FROM liked_categories) THEN 1 ELSE 0 END
                                   + CASE WHEN p.shop_id IN (SELECT shop_id FROM followed) THEN 1 ELSE 0 END AS fits
                            FROM products p JOIN shops s ON s.id = p.shop_id
                            LEFT JOIN also_bought b ON b.product_id = p.id
                            WHERE p.id NOT IN (SELECT product_id FROM known) AND
                        """ + OFFERED + """
                        )
                        SELECT id FROM candidates
                        WHERE buyers > 0 OR fits > 0
                        ORDER BY buyers DESC, fits DESC, rating_sum DESC, created_at DESC, id
                        LIMIT :limit
                        """)
                .param("sub", customerKeycloakSub)
                .param("compared", CUSTOMERS_COMPARED)
                .param("minBuyers", MIN_BUYERS)
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }
}
