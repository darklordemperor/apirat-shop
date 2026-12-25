package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.MallApplicationRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.model.MallApplication;
import com.apirat.shop.catalog.domain.model.MallApplicationStatus;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcMallApplicationRepository implements MallApplicationRepository {

    private static final String COLUMNS = """
            a.id, a.shop_id, a.statement, a.status, a.decision_reason, a.decided_at, a.created_at
            """;

    private final JdbcClient jdbcClient;

    public JdbcMallApplicationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void insert(MallApplication application) {
        try {
            jdbcClient
                    .sql("""
                            INSERT INTO mall_applications (id, shop_id, statement, status, created_at)
                            VALUES (:id, :shopId, :statement, :status, :createdAt)
                            """)
                    .param("id", application.id())
                    .param("shopId", application.shopId())
                    .param("statement", application.statement())
                    .param("status", application.status().name())
                    .param("createdAt", JdbcTimestamps.toUtc(application.createdAt()))
                    .update();
        } catch (DuplicateKeyException ex) {
            throw new BusinessConflictException(
                    "already-applied", "The shop already has a pending or approved Mall application");
        }
    }

    @Override
    public Optional<MallApplication> findById(UUID id) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + " FROM mall_applications a WHERE a.id = :id")
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public Optional<MallApplication> findLatestByShop(UUID shopId) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                         FROM mall_applications a
                        WHERE a.shop_id = :shopId
                        ORDER BY a.created_at DESC
                        LIMIT 1
                        """)
                .param("shopId", shopId)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public List<ApplicationWithShop> findAll(MallApplicationStatus status, int limit, int offset) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                        , s.name AS shop_name, s.description AS shop_description
                         FROM mall_applications a
                         JOIN shops s ON s.id = a.shop_id
                        WHERE a.status = :status
                        ORDER BY a.created_at, a.id
                        LIMIT :limit OFFSET :offset
                        """)
                .param("status", status.name())
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, rowNum) -> new ApplicationWithShop(
                        mapRow(rs, rowNum), rs.getString("shop_name"), rs.getString("shop_description")))
                .list();
    }

    @Override
    public Optional<MallApplication> decide(
            UUID id,
            MallApplicationStatus from,
            MallApplicationStatus to,
            String reason,
            String decidedBy,
            Instant decidedAt) {
        return jdbcClient
                .sql("""
                        UPDATE mall_applications a
                           SET status = :to, decision_reason = :reason, decided_by = :decidedBy, decided_at = :decidedAt
                         WHERE a.id = :id AND a.status = :from
                        RETURNING
                        """ + COLUMNS)
                .param("to", to.name())
                .param("reason", reason)
                .param("decidedBy", decidedBy)
                .param("decidedAt", JdbcTimestamps.toUtc(decidedAt))
                .param("id", id)
                .param("from", from.name())
                .query(this::mapRow)
                .optional();
    }

    private MallApplication mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new MallApplication(
                rs.getObject("id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("statement"),
                MallApplicationStatus.valueOf(rs.getString("status")),
                rs.getString("decision_reason"),
                rs.getObject("decided_at") == null ? null : JdbcTimestamps.instant(rs, "decided_at"),
                JdbcTimestamps.instant(rs, "created_at"));
    }
}
