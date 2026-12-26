package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.user.application.port.SellerApplicationRepository;
import com.apirat.shop.user.domain.exception.BusinessConflictException;
import com.apirat.shop.user.domain.model.SellerApplication;
import com.apirat.shop.user.domain.model.SellerApplicationStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSellerApplicationRepository implements SellerApplicationRepository {

    private static final String COLUMNS = """
            a.id, a.user_id, a.shop_name, a.description, a.phone, a.pickup_address, a.status,
            a.rejection_reason, a.reviewed_by, a.reviewed_at, a.created_at
            """;

    private final JdbcClient jdbcClient;

    public JdbcSellerApplicationRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void insert(SellerApplication application) {
        try {
            jdbcClient
                    .sql("""
                            INSERT INTO seller_applications
                                (id, user_id, shop_name, description, phone, pickup_address, status, created_at)
                            VALUES
                                (:id, :userId, :shopName, :description, :phone, :pickupAddress, :status, :createdAt)
                            """)
                    .param("id", application.id())
                    .param("userId", application.userId())
                    .param("shopName", application.shopName())
                    .param("description", application.description())
                    .param("phone", application.phone())
                    .param("pickupAddress", application.pickupAddress())
                    .param("status", application.status().name())
                    .param("createdAt", toUtc(application.createdAt()))
                    .update();
        } catch (DuplicateKeyException ex) {
            throw new BusinessConflictException(
                    "already-applied", "You already have a pending or approved seller application");
        }
    }

    @Override
    public Optional<SellerApplication> findById(UUID id) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + " FROM seller_applications a WHERE a.id = :id")
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public Optional<SellerApplication> findLatestByUserId(UUID userId) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                         FROM seller_applications a
                        WHERE a.user_id = :userId
                        ORDER BY a.created_at DESC
                        LIMIT 1
                        """)
                .param("userId", userId)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public List<ApplicationWithApplicant> findAll(SellerApplicationStatus statusOrNull, int limit, int offset) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                        , u.username, u.email
                         FROM seller_applications a
                         JOIN users u ON u.id = a.user_id
                        WHERE (CAST(:status AS VARCHAR) IS NULL OR a.status = :status)
                        ORDER BY a.created_at, a.id
                        LIMIT :limit OFFSET :offset
                        """)
                .param("status", statusOrNull == null ? null : statusOrNull.name())
                .param("limit", limit)
                .param("offset", offset)
                .query((rs, rowNum) -> new ApplicationWithApplicant(
                        mapRow(rs, rowNum), rs.getString("username"), rs.getString("email")))
                .list();
    }

    @Override
    public Optional<SellerApplication> review(
            UUID id, SellerApplicationStatus decision, String rejectionReason, String reviewedBy, Instant reviewedAt) {
        return jdbcClient
                .sql("""
                        UPDATE seller_applications a
                           SET status = :decision,
                               rejection_reason = :rejectionReason,
                               reviewed_by = :reviewedBy,
                               reviewed_at = :reviewedAt
                         WHERE a.id = :id AND a.status = 'PENDING'
                        RETURNING
                        """ + COLUMNS)
                .param("decision", decision.name())
                .param("rejectionReason", rejectionReason)
                .param("reviewedBy", reviewedBy)
                .param("reviewedAt", toUtc(reviewedAt))
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    private SellerApplication mapRow(ResultSet rs, int rowNum) throws SQLException {
        OffsetDateTime reviewedAt = rs.getObject("reviewed_at", OffsetDateTime.class);
        return new SellerApplication(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("shop_name"),
                rs.getString("description"),
                rs.getString("phone"),
                rs.getString("pickup_address"),
                SellerApplicationStatus.valueOf(rs.getString("status")),
                rs.getString("rejection_reason"),
                rs.getString("reviewed_by"),
                reviewedAt == null ? null : reviewedAt.toInstant(),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private static OffsetDateTime toUtc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
