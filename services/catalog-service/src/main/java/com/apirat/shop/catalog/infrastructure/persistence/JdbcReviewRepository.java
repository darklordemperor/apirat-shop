package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ReviewRepository;
import com.apirat.shop.catalog.domain.model.Rating;
import com.apirat.shop.catalog.domain.model.Review;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcReviewRepository implements ReviewRepository {

    static final String COLUMNS = """
            r.id, r.product_id, r.customer_keycloak_sub, r.reviewer_name, r.stars, r.text, r.created_at, r.updated_at,
            r.seller_reply, r.seller_replied_at, r.helpful_count,
            ARRAY(SELECT i.id FROM review_pictures i WHERE i.review_id = r.id ORDER BY i.added_at, i.id) AS picture_ids
            """;

    private static final String SELECT = "SELECT " + COLUMNS + " FROM reviews r ";

    private static final String HAS_PICTURES = "EXISTS (SELECT 1 FROM review_pictures i WHERE i.review_id = r.id)";
    private static final String OF_PRODUCT = """
            WHERE r.product_id = :productId AND (CAST(:stars AS INT) IS NULL OR r.stars = :stars)
              AND (NOT :withPictures OR %s)
            """.formatted(HAS_PICTURES);
    private static final String OF_SHOP = """
            FROM reviews r JOIN products p ON p.id = r.product_id
            WHERE p.shop_id = :shopId AND p.deleted_at IS NULL AND (NOT :unansweredOnly OR r.seller_reply IS NULL)
            """;

    private final JdbcClient jdbcClient;
    private final UnusedPictures files;

    public JdbcReviewRepository(JdbcClient jdbcClient, UnusedPictures files) {
        this.jdbcClient = jdbcClient;
        this.files = files;
    }

    @Override
    public void addPurchase(String customerKeycloakSub, UUID productId, Instant completedAt, Instant remindAt) {
        jdbcClient
                .sql("""
                        WITH added AS (
                            INSERT INTO purchases (customer_keycloak_sub, product_id, completed_at, remind_at)
                            VALUES (:sub, :productId, :completedAt, :remindAt)
                            ON CONFLICT DO NOTHING
                            RETURNING product_id
                        )
                        UPDATE products SET buyer_count = buyer_count + 1 WHERE id IN (SELECT product_id FROM added)
                        """)
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .param("completedAt", JdbcTimestamps.toUtc(completedAt))
                .param("remindAt", JdbcTimestamps.toUtc(remindAt))
                .update();
    }

    @Override
    public List<DueReminder> takeDueReminders(Instant now, int limit) {
        return jdbcClient
                .sql("""
                        WITH due AS (
                            SELECT customer_keycloak_sub, product_id FROM purchases
                            WHERE remind_at <= :now
                            ORDER BY remind_at, customer_keycloak_sub
                            LIMIT :limit
                            FOR UPDATE SKIP LOCKED
                        ), taken AS (
                            UPDATE purchases p SET remind_at = NULL FROM due
                            WHERE p.customer_keycloak_sub = due.customer_keycloak_sub AND p.product_id = due.product_id
                            RETURNING p.customer_keycloak_sub, p.product_id
                        )
                        SELECT customer_keycloak_sub, product_id FROM taken t
                        WHERE NOT EXISTS (SELECT 1 FROM reviews r
                                          WHERE r.product_id = t.product_id
                                            AND r.customer_keycloak_sub = t.customer_keycloak_sub)
                        ORDER BY customer_keycloak_sub, product_id
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query(DueReminder.class)
                .list();
    }

    @Override
    public boolean hasPurchased(String customerKeycloakSub, UUID productId) {
        return jdbcClient
                .sql("""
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
        jdbcClient
                .sql("DELETE FROM purchases WHERE customer_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .update();
    }

    @Override
    public ReviewPage findByProduct(UUID productId, Integer stars, boolean withPictures, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) FROM reviews r " + OF_PRODUCT)
                .param("productId", productId)
                .param("stars", stars, Types.INTEGER)
                .param("withPictures", withPictures)
                .query(Long.class)
                .single();
        return new ReviewPage(
                jdbcClient
                        .sql(SELECT + OF_PRODUCT + """
                                ORDER BY helpful_count DESC, created_at DESC, id
                                LIMIT :limit OFFSET :offset
                                """)
                        .param("productId", productId)
                        .param("stars", stars, Types.INTEGER)
                        .param("withPictures", withPictures)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query(JdbcReviewRepository::mapRow)
                        .list(),
                page,
                size,
                total,
                countReviews(productId));
    }

    private ReviewCounts countReviews(UUID productId) {
        return jdbcClient
                .sql("""
                        SELECT ARRAY(SELECT count(r.id) FROM generate_series(1, 5) s
                                     LEFT JOIN reviews r ON r.product_id = :productId AND r.stars = s
                                     GROUP BY s ORDER BY s) AS by_stars,
                               (SELECT count(*) FROM reviews r WHERE r.product_id = :productId AND %s) AS with_pictures
                        """.formatted(HAS_PICTURES))
                .param("productId", productId)
                .query((rs, rowNum) -> new ReviewCounts(
                        List.of((Long[]) rs.getArray("by_stars").getArray()), rs.getLong("with_pictures")))
                .single();
    }

    @Override
    public Optional<Review> findByCustomer(String customerKeycloakSub, UUID productId) {
        return jdbcClient
                .sql(SELECT + "WHERE customer_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .query(JdbcReviewRepository::mapRow)
                .optional();
    }

    @Override
    public Optional<Review> findById(UUID id) {
        return jdbcClient
                .sql(SELECT + "WHERE id = :id")
                .param("id", id)
                .query(JdbcReviewRepository::mapRow)
                .optional();
    }

    @Override
    public ShopReviewPage findByShop(UUID shopId, boolean unansweredOnly, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) " + OF_SHOP)
                .param("shopId", shopId)
                .param("unansweredOnly", unansweredOnly)
                .query(Long.class)
                .single();
        return new ShopReviewPage(
                jdbcClient
                        .sql("SELECT " + COLUMNS + ", p.name AS product_name, p.slug AS product_slug " + OF_SHOP
                                + "ORDER BY r.created_at DESC, r.id LIMIT :limit OFFSET :offset")
                        .param("shopId", shopId)
                        .param("unansweredOnly", unansweredOnly)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query((rs, rowNum) -> new ShopReview(
                                mapRow(rs, rowNum), rs.getString("product_name"), rs.getString("product_slug")))
                        .list(),
                page,
                size,
                total);
    }

    @Override
    public boolean setReply(UUID id, String reply, Instant repliedAt) {
        return jdbcClient
                        .sql("UPDATE reviews SET seller_reply = :reply, seller_replied_at = :repliedAt WHERE id = :id")
                        .param("reply", reply, Types.VARCHAR)
                        .param(
                                "repliedAt",
                                reply == null ? null : JdbcTimestamps.toUtc(repliedAt),
                                Types.TIMESTAMP_WITH_TIMEZONE)
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public void save(Review review) {
        jdbcClient
                .sql("""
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
    @Transactional(propagation = Propagation.MANDATORY)
    public void addPicture(UUID id, StoredPicture picture, Instant now) {
        files.use(picture.id());
        jdbcClient
                .sql("""
                        INSERT INTO review_pictures (id, review_id, content_type, has_small, added_at)
                        VALUES (:id, :reviewId, :contentType, :hasSmall, :now)
                        """)
                .param("id", picture.id())
                .param("reviewId", id)
                .param("contentType", picture.contentType())
                .param("hasSmall", picture.hasSmall())
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean removePicture(UUID id, UUID pictureId, Instant now) {
        List<UUID> removed = jdbcClient
                .sql("DELETE FROM review_pictures WHERE id = :pictureId AND review_id = :id RETURNING id")
                .param("pictureId", pictureId)
                .param("id", id)
                .query(UUID.class)
                .list();
        files.release(removed, now);
        return !removed.isEmpty();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void delete(UUID id, Instant now) {
        files.release(
                jdbcClient
                        .sql("DELETE FROM review_pictures WHERE review_id = :id RETURNING id")
                        .param("id", id)
                        .query(UUID.class)
                        .list(),
                now);
        jdbcClient.sql("DELETE FROM reviews WHERE id = :id").param("id", id).update();
    }

    @Override
    public void addVote(UUID id, String customerKeycloakSub) {
        jdbcClient.sql("""
                        WITH added AS (
                            INSERT INTO review_votes (review_id, customer_keycloak_sub) VALUES (:id, :sub)
                            ON CONFLICT DO NOTHING RETURNING review_id)
                        UPDATE reviews SET helpful_count = helpful_count + 1 WHERE id IN (SELECT review_id FROM added)
                        """).param("id", id).param("sub", customerKeycloakSub).update();
    }

    @Override
    public void removeVote(UUID id, String customerKeycloakSub) {
        jdbcClient.sql("""
                        WITH removed AS (
                            DELETE FROM review_votes WHERE review_id = :id AND customer_keycloak_sub = :sub
                            RETURNING review_id)
                        UPDATE reviews SET helpful_count = helpful_count - 1 WHERE id IN (SELECT review_id FROM removed)
                        """).param("id", id).param("sub", customerKeycloakSub).update();
    }

    @Override
    public List<UUID> findVotes(UUID productId, String customerKeycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT v.review_id FROM review_votes v JOIN reviews r ON r.id = v.review_id
                        WHERE r.product_id = :productId AND v.customer_keycloak_sub = :sub
                        """)
                .param("productId", productId)
                .param("sub", customerKeycloakSub)
                .query(UUID.class)
                .list();
    }

    @Override
    public Rating findRating(UUID productId) {
        return jdbcClient
                .sql("SELECT rating_count AS count, rating_sum AS sum FROM products WHERE id = :id")
                .param("id", productId)
                .query(Rating.class)
                .single();
    }

    @Override
    public void lockProduct(UUID productId) {
        jdbcClient
                .sql("SELECT 1 FROM products WHERE id = :id FOR UPDATE")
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
                        """).param("id", productId).update();
    }

    static Review mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Review(
                rs.getObject("id", UUID.class),
                rs.getObject("product_id", UUID.class),
                rs.getString("customer_keycloak_sub"),
                rs.getString("reviewer_name"),
                rs.getInt("stars"),
                rs.getString("text"),
                JdbcTimestamps.instant(rs, "created_at"),
                JdbcTimestamps.instant(rs, "updated_at"),
                rs.getString("seller_reply"),
                rs.getObject("seller_replied_at") == null ? null : JdbcTimestamps.instant(rs, "seller_replied_at"),
                List.of((UUID[]) rs.getArray("picture_ids").getArray()),
                rs.getInt("helpful_count"));
    }
}
