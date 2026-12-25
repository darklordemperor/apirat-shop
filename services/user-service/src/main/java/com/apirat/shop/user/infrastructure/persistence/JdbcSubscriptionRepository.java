package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.user.application.port.SubscriptionRepository;
import com.apirat.shop.user.domain.model.BillingPeriod;
import com.apirat.shop.user.domain.model.MembershipTier;
import com.apirat.shop.user.domain.model.PurchaseKind;
import com.apirat.shop.user.domain.model.PurchaseStatus;
import com.apirat.shop.user.domain.model.Subscription;
import com.apirat.shop.user.domain.model.SubscriptionPurchase;
import com.apirat.shop.user.domain.model.SubscriptionTerm;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSubscriptionRepository implements SubscriptionRepository {

    private static final String SELECT_TERM = """
            SELECT id, user_id, tier, period, full_price, starts_at, ends_at FROM subscription_terms
            """;
    private static final String SELECT_PURCHASE = """
            SELECT id, user_id, kind, tier, period, amount, full_price, upgraded_term_id, status, expires_at, created_at,
                   renewal
            FROM subscription_purchases
            """;

    private final JdbcClient jdbcClient;

    public JdbcSubscriptionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Subscription findSubscription(UUID userId, Instant now) {
        return new Subscription(jdbcClient
                .sql(SELECT_TERM + "WHERE user_id = :userId AND ends_at > :now ORDER BY starts_at")
                .param("userId", userId)
                .param("now", toUtc(now))
                .query(this::mapTerm)
                .list());
    }

    @Override
    public Optional<SubscriptionTerm> findTerm(UUID termId) {
        return jdbcClient
                .sql(SELECT_TERM + "WHERE id = :id")
                .param("id", termId)
                .query(this::mapTerm)
                .optional();
    }

    @Override
    public Optional<SubscriptionTerm> findLastTerm(UUID userId) {
        return jdbcClient
                .sql(SELECT_TERM + "WHERE user_id = :userId ORDER BY ends_at DESC LIMIT 1")
                .param("userId", userId)
                .query(this::mapTerm)
                .optional();
    }

    @Override
    public void insertTerm(SubscriptionTerm term, Instant now) {
        jdbcClient
                .sql("""
                        INSERT INTO subscription_terms
                            (id, user_id, tier, period, full_price, starts_at, ends_at, created_at, updated_at)
                        VALUES (:id, :userId, :tier, :period, :fullPrice, :startsAt, :endsAt, :now, :now)
                        """)
                .param("id", term.id())
                .param("userId", term.userId())
                .param("tier", term.tier().name())
                .param("period", term.period().name())
                .param("fullPrice", term.fullPrice())
                .param("startsAt", toUtc(term.startsAt()))
                .param("endsAt", toUtc(term.endsAt()))
                .param("now", toUtc(now))
                .update();
    }

    @Override
    public void updateTerm(SubscriptionTerm term, Instant now) {
        jdbcClient
                .sql("""
                        UPDATE subscription_terms SET tier = :tier, full_price = :fullPrice, updated_at = :now
                        WHERE id = :id
                        """)
                .param("tier", term.tier().name())
                .param("fullPrice", term.fullPrice())
                .param("now", toUtc(now))
                .param("id", term.id())
                .update();
    }

    @Override
    public void insertPurchase(SubscriptionPurchase purchase) {
        jdbcClient
                .sql("""
                        INSERT INTO subscription_purchases
                            (id, user_id, kind, tier, period, amount, full_price, upgraded_term_id, status,
                             expires_at, created_at, updated_at, renewal)
                        VALUES (:id, :userId, :kind, :tier, :period, :amount, :fullPrice, :termId, :status,
                                :expiresAt, :now, :now, :renewal)
                        """)
                .param("id", purchase.id())
                .param("userId", purchase.userId())
                .param("kind", purchase.kind().name())
                .param("tier", purchase.tier().name())
                .param("period", purchase.period().name())
                .param("amount", purchase.amount())
                .param("fullPrice", purchase.fullPrice())
                .param("termId", purchase.upgradedTermId())
                .param("status", purchase.status().name())
                .param("expiresAt", toUtc(purchase.expiresAt()))
                .param("now", toUtc(purchase.createdAt()))
                .param("renewal", purchase.renewal())
                .update();
    }

    @Override
    public Optional<SubscriptionPurchase> findPurchase(UUID purchaseId) {
        return jdbcClient
                .sql(SELECT_PURCHASE + "WHERE id = :id")
                .param("id", purchaseId)
                .query(this::mapPurchase)
                .optional();
    }

    @Override
    public Optional<SubscriptionPurchase> findPendingPurchase(UUID userId) {
        return jdbcClient
                .sql(SELECT_PURCHASE + "WHERE user_id = :userId AND status = 'PENDING_PAYMENT'")
                .param("userId", userId)
                .query(this::mapPurchase)
                .optional();
    }

    @Override
    public boolean decidePurchase(UUID purchaseId, PurchaseStatus decision, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE subscription_purchases SET status = :status, updated_at = :now
                        WHERE id = :id AND status = 'PENDING_PAYMENT'
                        """)
                        .param("status", decision.name())
                        .param("now", toUtc(now))
                        .param("id", purchaseId)
                        .update()
                == 1;
    }

    private SubscriptionTerm mapTerm(ResultSet rs, int rowNum) throws SQLException {
        return new SubscriptionTerm(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                MembershipTier.valueOf(rs.getString("tier")),
                BillingPeriod.valueOf(rs.getString("period")),
                rs.getBigDecimal("full_price"),
                instant(rs, "starts_at"),
                instant(rs, "ends_at"));
    }

    private SubscriptionPurchase mapPurchase(ResultSet rs, int rowNum) throws SQLException {
        return new SubscriptionPurchase(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                PurchaseKind.valueOf(rs.getString("kind")),
                MembershipTier.valueOf(rs.getString("tier")),
                BillingPeriod.valueOf(rs.getString("period")),
                rs.getBigDecimal("amount"),
                rs.getBigDecimal("full_price"),
                rs.getObject("upgraded_term_id", UUID.class),
                PurchaseStatus.valueOf(rs.getString("status")),
                instant(rs, "expires_at"),
                instant(rs, "created_at"),
                rs.getBoolean("renewal"));
    }

    private static OffsetDateTime toUtc(Instant instant) {
        return OffsetDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        return rs.getObject(column, OffsetDateTime.class).toInstant();
    }
}
