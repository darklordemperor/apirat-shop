package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.support.port.PersonalData;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Reviews and answered questions stay without a name and pictures: other customers rely on them. Chats are deleted for the shop as well. */
@Repository
public class JdbcPersonalData implements PersonalData {

    private static final String EXPORT = """
            SELECT json_build_object(
                'wishlist', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT p.name, p.slug, w.added_at FROM wishlist_items w JOIN products p ON p.id = w.product_id
                    WHERE w.customer_keycloak_sub = :sub ORDER BY w.added_at
                ) t),
                'followedShops', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT s.name, f.followed_at FROM shop_followers f JOIN shops s ON s.id = f.shop_id
                    WHERE f.customer_keycloak_sub = :sub ORDER BY f.followed_at
                ) t),
                'reviews', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT p.name AS product, r.stars, r.text, r.seller_reply, r.created_at, r.updated_at,
                           ARRAY(SELECT '/api/v1/products/pictures/' || i.id FROM review_pictures i
                                 WHERE i.review_id = r.id ORDER BY i.added_at, i.id) AS pictures
                    FROM reviews r JOIN products p ON p.id = r.product_id
                    WHERE r.customer_keycloak_sub = :sub ORDER BY r.created_at
                ) t),
                'helpfulReviews', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT p.name AS product, r.text
                    FROM review_votes v JOIN reviews r ON r.id = v.review_id JOIN products p ON p.id = r.product_id
                    WHERE v.customer_keycloak_sub = :sub ORDER BY r.created_at
                ) t),
                'questions', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT p.name AS product, q.text, q.asked_at, q.answer, q.answered_at
                    FROM product_questions q JOIN products p ON p.id = q.product_id
                    WHERE q.customer_keycloak_sub = :sub ORDER BY q.asked_at
                ) t),
                'chatMessages', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT s.name AS shop, m.from_shop, m.text, m.sent_at,
                           '/api/v1/conversations/' || c.shop_id || '/pictures/' || m.picture_id AS picture
                    FROM conversations c JOIN chat_messages m ON m.conversation_id = c.id JOIN shops s ON s.id = c.shop_id
                    WHERE c.customer_keycloak_sub = :sub ORDER BY m.id
                ) t),
                'chatReports', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT s.name AS shop, r.reason, r.status, r.created_at
                    FROM chat_reports r JOIN conversations c ON c.id = r.conversation_id JOIN shops s ON s.id = c.shop_id
                    WHERE c.customer_keycloak_sub = :sub AND NOT r.by_shop ORDER BY r.created_at
                ) t),
                'contentReports', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT p.name AS product, r.review_id IS NOT NULL AS about_review,
                           r.question_id IS NOT NULL AS about_question, r.category, r.reason, r.status, r.created_at
                    FROM content_reports r JOIN products p ON p.id = r.product_id
                    WHERE r.reporter_keycloak_sub = :sub ORDER BY r.created_at
                ) t),
                'searches', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT term, day FROM search_terms WHERE customer_keycloak_sub = :sub
                    UNION ALL SELECT term, day FROM missed_searches WHERE customer_keycloak_sub = :sub
                    ORDER BY day, term
                ) t)
            )::text
            """;

    private static final List<String> ERASE = List.of("""
            DELETE FROM wishlist_items WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM shop_followers WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM purchases WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM search_terms WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM missed_searches WHERE customer_keycloak_sub = :sub
            """, """
            WITH removed AS (DELETE FROM review_votes WHERE customer_keycloak_sub = :sub RETURNING review_id)
            UPDATE reviews SET helpful_count = helpful_count - 1 WHERE id IN (SELECT review_id FROM removed)
            """, """
            DELETE FROM content_reports WHERE reporter_keycloak_sub = :sub
            """, """
            INSERT INTO unused_pictures (picture_id, delete_after)
            SELECT m.picture_id, now() FROM chat_messages m JOIN conversations c ON c.id = m.conversation_id
            WHERE c.customer_keycloak_sub = :sub AND m.picture_id IS NOT NULL
            """, """
            DELETE FROM conversations WHERE customer_keycloak_sub = :sub
            """, """
            WITH removed AS (
                DELETE FROM review_pictures i USING reviews r
                WHERE r.id = i.review_id AND r.customer_keycloak_sub = :sub RETURNING i.id)
            INSERT INTO unused_pictures (picture_id, delete_after) SELECT id, now() FROM removed
            """, """
            DELETE FROM product_questions WHERE customer_keycloak_sub = :sub AND answer IS NULL
            """, """
            UPDATE product_questions SET customer_name = '' WHERE customer_keycloak_sub = :sub
            """, """
            UPDATE reviews SET reviewer_name = '' WHERE customer_keycloak_sub = :sub
            """);

    private final JdbcClient jdbcClient;

    public JdbcPersonalData(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public String export(String keycloakSub) {
        return jdbcClient
                .sql(EXPORT)
                .param("sub", keycloakSub)
                .query(String.class)
                .single();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void erase(String keycloakSub) {
        ERASE.forEach(
                statement -> jdbcClient.sql(statement).param("sub", keycloakSub).update());
    }
}
