package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.domain.model.Rating;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcReviewRepository implements ReviewRepository {

    private static final String SELECT = """
            SELECT id, product_id, customer_keycloak_sub, reviewer_name, stars, text, created_at, updated_at
            FROM reviews
            """;

    private final JdbcClient jdbcClient;

    public JdbcReviewRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void addPurchase(String customerKeycloakSub, UUID productId, Instant completedAt) {
        jdbcClient.sql("""
                        INSERT INTO purchases (customer_keycloak_sub, product_id, completed_at)
                        VALUES (:sub, :productId, :completedAt)
                        ON CONFLICT DO NOTHING
                        """)
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .param("completedAt", JdbcTimestamps.toUtc(completedAt))
                .update();
    }

    @Override
    public boolean hasPurchased(String customerKeycloakSub, UUID productId) {
        return jdbcClient.sql("""
                        SELECT EXISTS (
                            SELECT 1 FROM purchases WHERE customer_keycloak_sub = :sub AND product_id = :productId)
                        """)
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public void removePurchase(String customerKeycloakSub, UUID productId) {
        jdbcClient.sql("DELETE FROM purchases WHERE customer_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .update();
    }

    @Override
    public ReviewPage findByProduct(UUID productId, int page, int size) {
        return new ReviewPage(
                jdbcClient.sql(SELECT + """
                                WHERE product_id = :productId
                                ORDER BY created_at DESC, id
                                LIMIT :limit OFFSET :offset
                                """)
                        .param("productId", productId)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query(JdbcReviewRepository::mapRow)
                        .list(),
                page, size, findRating(productId).count());
    }

    @Override
    public Optional<Review> findByCustomer(String customerKeycloakSub, UUID productId) {
        return jdbcClient.sql(SELECT + "WHERE customer_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .query(JdbcReviewRepository::mapRow)
                .optional();
    }

    @Override
    public Optional<Review> findById(UUID id) {
        return jdbcClient.sql(SELECT + "WHERE id = :id")
                .param("id", id)
                .query(JdbcReviewRepository::mapRow)
                .optional();
    }

    @Override
    public void save(Review review) {
        jdbcClient.sql("""
                        INSERT INTO reviews
                            (id, product_id, customer_keycloak_sub, reviewer_name, stars, text, created_at, updated_at)
                        VALUES (:id, :productId, :sub, :reviewerName, :stars, :text, :createdAt, :updatedAt)
                        ON CONFLICT (product_id, customer_keycloak_sub) DO UPDATE
                        SET reviewer_name = excluded.reviewer_name, stars = excluded.stars, text = excluded.text,
                            updated_at = excluded.updated_at
                        """)
                .param("id", review.id())
                .param("productId", review.productId())
                .param("sub", review.customerKeycloakSub())
                .param("reviewerName", review.reviewerName())
                .param("stars", review.stars())
                .param("text", review.text())
                .param("createdAt", JdbcTimestamps.toUtc(review.createdAt()))
                .param("updatedAt", JdbcTimestamps.toUtc(review.updatedAt()))
                .update();
    }

    @Override
    public void delete(UUID id) {
        jdbcClient.sql("DELETE FROM reviews WHERE id = :id").param("id", id).update();
    }

    @Override
    public Rating findRating(UUID productId) {
        return jdbcClient.sql("SELECT rating_count AS count, rating_sum AS sum FROM products WHERE id = :id")
                .param("id", productId)
                .query(Rating.class)
                .single();
    }

    @Override
    public void lockProduct(UUID productId) {
        jdbcClient.sql("SELECT 1 FROM products WHERE id = :id FOR UPDATE")
                .param("id", productId)
                .query(Integer.class)
                .single();
    }

    @Override
    public void refreshRating(UUID productId) {
        jdbcClient.sql("""
                        UPDATE products SET (rating_count, rating_sum) = (
                            SELECT count(*), coalesce(sum(stars), 0) FROM reviews WHERE product_id = :id)
                        WHERE id = :id
                        """)
                .param("id", productId)
                .update();
    }

    private static Review mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Review(
                rs.getObject("id", UUID.class),
                rs.getObject("product_id", UUID.class),
                rs.getString("customer_keycloak_sub"),
                rs.getString("reviewer_name"),
                rs.getInt("stars"),
                rs.getString("text"),
                JdbcTimestamps.instant(rs, "created_at"),
                JdbcTimestamps.instant(rs, "updated_at"));
    }
}
