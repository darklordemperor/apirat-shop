package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ContentReportRepository;
import com.apirat.shop.catalog.domain.model.ContentReport;
import com.apirat.shop.catalog.domain.model.ContentReport.Category;
import com.apirat.shop.catalog.domain.model.ContentReport.Complaint;
import com.apirat.shop.catalog.domain.model.ContentReport.Target;
import com.apirat.shop.catalog.domain.model.Question;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcContentReportRepository implements ContentReportRepository {

    private static final String OPEN = """
            FROM content_reports c
            JOIN products p ON p.id = c.product_id
            JOIN shops s ON s.id = p.shop_id
            WHERE c.status = 'OPEN' AND p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden AND NOT s.seller_blocked
            GROUP BY c.product_id, c.review_id, c.question_id
            """;

    private final JdbcClient jdbcClient;

    public JdbcContentReportRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean add(Target target, String reporterKeycloakSub, Complaint complaint, Instant now) {
        return jdbcClient
                        .sql("""
                        INSERT INTO content_reports
                            (id, product_id, review_id, question_id, reporter_keycloak_sub, category, reason, created_at)
                        VALUES (:id, :productId, :reviewId, :questionId, :reporter, :category, :reason, :now)
                        ON CONFLICT DO NOTHING
                        """)
                        .param("id", UUID.randomUUID())
                        .param("productId", target.productId())
                        .param("reviewId", target.reviewId(), Types.OTHER)
                        .param("questionId", target.questionId(), Types.OTHER)
                        .param("reporter", reporterKeycloakSub)
                        .param("category", complaint.category().name())
                        .param("reason", complaint.text())
                        .param("now", JdbcTimestamps.toUtc(now))
                        .update()
                == 1;
    }

    @Override
    public int countBy(String reporterKeycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT count(*) FROM content_reports
                        WHERE reporter_keycloak_sub = :reporter AND status = 'OPEN'
                        """)
                .param("reporter", reporterKeycloakSub)
                .query(Integer.class)
                .single();
    }

    @Override
    public ReportPage findAll(int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) FROM (SELECT 1 " + OPEN + ") open")
                .query(Long.class)
                .single();
        // An admin has seen enough after ten complaints about the same thing
        List<ContentReport> items = jdbcClient
                .sql("""
                        SELECT open.*, p.name AS product_name, p.slug AS product_slug, s.name AS shop_name,
                               q.customer_name, q.text AS question, q.asked_at, q.answer, q.answered_at,
                        """ + JdbcReviewRepository.COLUMNS + """
                        FROM (
                            SELECT c.product_id AS reported_product_id, c.review_id, c.question_id, count(*) AS reports,
                                   min(c.created_at) AS first_reported_at,
                                   (array_agg(c.category ORDER BY c.created_at, c.id))[1 : 10] AS categories,
                                   (array_agg(c.reason ORDER BY c.created_at, c.id))[1 : 10] AS reasons
                        """ + OPEN + """
                            ORDER BY min(c.created_at), c.product_id, c.review_id, c.question_id
                            LIMIT :limit OFFSET :offset
                        ) open
                        JOIN products p ON p.id = open.reported_product_id
                        JOIN shops s ON s.id = p.shop_id
                        LEFT JOIN reviews r ON r.id = open.review_id
                        LEFT JOIN product_questions q ON q.id = open.question_id
                        ORDER BY open.first_reported_at, open.reported_product_id, open.review_id, open.question_id
                        """)
                .param("limit", size)
                .param("offset", (long) page * size)
                .query(JdbcContentReportRepository::mapRow)
                .list();
        return new ReportPage(items, page, size, total);
    }

    @Override
    public boolean decide(Target target, boolean removed, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE content_reports SET status = :status, decided_at = :now
                        WHERE product_id = :productId AND review_id IS NOT DISTINCT FROM CAST(:reviewId AS UUID)
                          AND question_id IS NOT DISTINCT FROM CAST(:questionId AS UUID)
                          AND status = 'OPEN'
                        """)
                        .param("status", removed ? "REMOVED" : "DISMISSED")
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("productId", target.productId())
                        .param("reviewId", target.reviewId(), Types.OTHER)
                        .param("questionId", target.questionId(), Types.OTHER)
                        .update()
                > 0;
    }

    private static Question mapQuestion(ResultSet rs) throws SQLException {
        return new Question(
                rs.getObject("question_id", UUID.class),
                rs.getObject("reported_product_id", UUID.class),
                null,
                rs.getString("customer_name"),
                rs.getString("question"),
                JdbcTimestamps.instant(rs, "asked_at"),
                rs.getString("answer"),
                rs.getObject("answered_at") == null ? null : JdbcTimestamps.instant(rs, "answered_at"));
    }

    private static ContentReport mapRow(ResultSet rs, int rowNum) throws SQLException {
        String[] categories = (String[]) rs.getArray("categories").getArray();
        String[] reasons = (String[]) rs.getArray("reasons").getArray();
        return new ContentReport(
                rs.getObject("reported_product_id", UUID.class),
                rs.getString("product_name"),
                rs.getString("product_slug"),
                rs.getString("shop_name"),
                rs.getObject("review_id") == null ? null : JdbcReviewRepository.mapRow(rs, rowNum),
                rs.getObject("question_id") == null ? null : mapQuestion(rs),
                rs.getInt("reports"),
                IntStream.range(0, categories.length)
                        .mapToObj(i -> new Complaint(Category.valueOf(categories[i]), reasons[i]))
                        .toList(),
                JdbcTimestamps.instant(rs, "first_reported_at"));
    }
}
