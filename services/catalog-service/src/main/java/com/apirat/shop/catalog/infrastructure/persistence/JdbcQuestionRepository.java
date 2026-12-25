package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.QuestionRepository;
import com.apirat.shop.catalog.domain.model.Question;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcQuestionRepository implements QuestionRepository {

    private static final String SELECT = "SELECT q.* FROM product_questions q ";

    private static final String OF_SHOP = """
            FROM product_questions q JOIN products p ON p.id = q.product_id
            WHERE p.shop_id = :shopId AND p.deleted_at IS NULL AND (NOT :unansweredOnly OR q.answer IS NULL)
            """;

    private final JdbcClient jdbcClient;

    public JdbcQuestionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void add(Question question) {
        jdbcClient
                .sql("""
                        INSERT INTO product_questions
                            (id, product_id, customer_keycloak_sub, customer_name, text, asked_at)
                        VALUES (:id, :productId, :sub, :name, :text, :askedAt)
                        """)
                .param("id", question.id())
                .param("productId", question.productId())
                .param("sub", question.customerKeycloakSub())
                .param("name", question.customerName())
                .param("text", question.text())
                .param("askedAt", JdbcTimestamps.toUtc(question.askedAt()))
                .update();
    }

    @Override
    public Optional<Question> findById(UUID id) {
        return jdbcClient
                .sql(SELECT + "WHERE q.id = :id")
                .param("id", id)
                .query(JdbcQuestionRepository::mapRow)
                .optional();
    }

    @Override
    public QuestionPage findAnswered(UUID productId, int page, int size) {
        long total = jdbcClient
                .sql("""
                        SELECT count(*) FROM product_questions WHERE product_id = :productId AND answer IS NOT NULL
                        """)
                .param("productId", productId)
                .query(Long.class)
                .single();
        return new QuestionPage(
                jdbcClient
                        .sql(SELECT + """
                                WHERE q.product_id = :productId AND q.answer IS NOT NULL
                                ORDER BY q.asked_at DESC, q.id
                                LIMIT :limit OFFSET :offset
                                """)
                        .param("productId", productId)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query(JdbcQuestionRepository::mapRow)
                        .list(),
                page,
                size,
                total);
    }

    @Override
    public List<Question> findWaiting(String customerKeycloakSub, UUID productId) {
        return jdbcClient
                .sql(SELECT + """
                        WHERE q.customer_keycloak_sub = :sub AND q.product_id = :productId AND q.answer IS NULL
                        ORDER BY q.asked_at DESC, q.id
                        """)
                .param("sub", customerKeycloakSub)
                .param("productId", productId)
                .query(JdbcQuestionRepository::mapRow)
                .list();
    }

    @Override
    public ShopQuestionPage findByShop(UUID shopId, boolean unansweredOnly, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) " + OF_SHOP)
                .param("shopId", shopId)
                .param("unansweredOnly", unansweredOnly)
                .query(Long.class)
                .single();
        return new ShopQuestionPage(
                jdbcClient
                        .sql("SELECT q.*, p.name AS product_name, p.slug AS product_slug " + OF_SHOP
                                + "ORDER BY q.asked_at DESC, q.id LIMIT :limit OFFSET :offset")
                        .param("shopId", shopId)
                        .param("unansweredOnly", unansweredOnly)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query((rs, rowNum) -> new ShopQuestion(
                                mapRow(rs, rowNum), rs.getString("product_name"), rs.getString("product_slug")))
                        .list(),
                page,
                size,
                total);
    }

    @Override
    public boolean setAnswer(UUID id, String answer, Instant answeredAt) {
        return jdbcClient
                        .sql("UPDATE product_questions SET answer = :answer, answered_at = :now WHERE id = :id")
                        .param("answer", answer)
                        .param("now", JdbcTimestamps.toUtc(answeredAt))
                        .param("id", id)
                        .update()
                == 1;
    }

    @Override
    public void delete(UUID id) {
        jdbcClient
                .sql("DELETE FROM product_questions WHERE id = :id")
                .param("id", id)
                .update();
    }

    private static Question mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Question(
                rs.getObject("id", UUID.class),
                rs.getObject("product_id", UUID.class),
                rs.getString("customer_keycloak_sub"),
                rs.getString("customer_name"),
                rs.getString("text"),
                JdbcTimestamps.instant(rs, "asked_at"),
                rs.getString("answer"),
                rs.getObject("answered_at") == null ? null : JdbcTimestamps.instant(rs, "answered_at"));
    }
}
