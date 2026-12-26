package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.user.application.port.SubscriptionRenewalRepository;
import com.apirat.shop.user.domain.model.BillingPeriod;
import com.apirat.shop.user.domain.model.MembershipTier;
import com.apirat.shop.user.domain.model.SubscriptionRenewal;
import com.apirat.shop.user.domain.model.SubscriptionRenewal.Notice;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSubscriptionRenewalRepository implements SubscriptionRenewalRepository {

    private final JdbcClient jdbcClient;

    public JdbcSubscriptionRenewalRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<SubscriptionRenewal> find(UUID userId) {
        return jdbcClient.sql("""
                        SELECT user_id, term_id, tier, period, price, next_attempt_at, failed
                        FROM subscription_renewals WHERE user_id = :userId
                        """).param("userId", userId).query(this::map).optional();
    }

    @Override
    public void switchOn(UUID userId, Instant now) {
        jdbcClient
                .sql("""
                        INSERT INTO subscription_renewals (user_id, created_at) VALUES (:userId, :now)
                        ON CONFLICT (user_id) DO NOTHING
                        """)
                .param("userId", userId)
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    @Override
    public void switchOff(UUID userId) {
        jdbcClient
                .sql("DELETE FROM subscription_renewals WHERE user_id = :userId")
                .param("userId", userId)
                .update();
    }

    @Override
    public void save(SubscriptionRenewal renewal) {
        jdbcClient
                .sql("""
                        UPDATE subscription_renewals
                        SET term_id = :termId, tier = :tier, period = :period, price = :price,
                            next_attempt_at = :nextAttemptAt, failed = :failed
                        WHERE user_id = :userId
                        """)
                .param("termId", renewal.notice().termId())
                .param("tier", renewal.notice().tier().name())
                .param("period", renewal.notice().period().name())
                .param("price", renewal.notice().price())
                .param("nextAttemptAt", JdbcTimestamps.toUtc(renewal.notice().nextAttemptAt()))
                .param("failed", renewal.failed())
                .param("userId", renewal.userId())
                .update();
    }

    @Override
    public boolean markFailed(UUID userId) {
        return jdbcClient
                        .sql("UPDATE subscription_renewals SET failed = TRUE WHERE user_id = :userId AND NOT failed")
                        .param("userId", userId)
                        .update()
                == 1;
    }

    @Override
    public List<UUID> findDue(Instant endingBefore, Instant now, int limit) {
        return jdbcClient
                .sql("""
                        SELECT r.user_id FROM subscription_renewals r
                        JOIN users u ON u.id = r.user_id AND NOT u.blocked
                        CROSS JOIN LATERAL (
                            SELECT id, tier, ends_at FROM subscription_terms
                            WHERE user_id = r.user_id ORDER BY ends_at DESC LIMIT 1
                        ) t
                        WHERE t.ends_at <= :endingBefore
                          AND (r.term_id IS DISTINCT FROM t.id OR r.tier <> t.tier OR r.next_attempt_at <= :now)
                        ORDER BY t.ends_at LIMIT :limit
                        """)
                .param("endingBefore", JdbcTimestamps.toUtc(endingBefore))
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query(UUID.class)
                .list();
    }

    private SubscriptionRenewal map(ResultSet rs, int rowNum) throws SQLException {
        UUID termId = rs.getObject("term_id", UUID.class);
        return new SubscriptionRenewal(
                rs.getObject("user_id", UUID.class),
                termId == null
                        ? null
                        : new Notice(
                                termId,
                                MembershipTier.valueOf(rs.getString("tier")),
                                BillingPeriod.valueOf(rs.getString("period")),
                                rs.getBigDecimal("price"),
                                rs.getObject("next_attempt_at", OffsetDateTime.class)
                                        .toInstant()),
                rs.getBoolean("failed"));
    }
}
