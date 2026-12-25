package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.PointsRepository;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcPointsRepository implements PointsRepository {

    private static final String USABLE =
            " FROM point_lots WHERE customer_keycloak_sub = :sub AND remaining > 0 AND expires_at > :now ";

    private final JdbcClient jdbcClient;

    public JdbcPointsRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    private record Lot(UUID id, int remaining, Instant expiresAt) {}

    @Override
    public int balance(String customerKeycloakSub, Instant now) {
        return jdbcClient
                .sql("SELECT coalesce(sum(remaining), 0)" + USABLE)
                .param("sub", customerKeycloakSub)
                .param("now", JdbcTimestamps.toUtc(now))
                .query(Integer.class)
                .single();
    }

    @Override
    public Expiring nextToExpire(String customerKeycloakSub, Instant now) {
        return jdbcClient
                .sql("SELECT remaining, expires_at" + USABLE + "ORDER BY expires_at, id LIMIT 1")
                .param("sub", customerKeycloakSub)
                .param("now", JdbcTimestamps.toUtc(now))
                .query((rs, rowNum) -> new Expiring(rs.getInt("remaining"), JdbcTimestamps.instant(rs, "expires_at")))
                .optional()
                .orElse(null);
    }

    @Override
    public List<Entry> findHistory(String customerKeycloakSub, Instant now, int limit) {
        return jdbcClient
                .sql("""
                        SELECT * FROM (
                            SELECT kind, points, order_id, created_at AS at, expires_at
                            FROM point_lots WHERE customer_keycloak_sub = :sub
                            UNION ALL
                            SELECT 'EXPIRED', -remaining, order_id, expires_at, NULL
                            FROM point_lots
                            WHERE customer_keycloak_sub = :sub AND remaining > 0 AND expires_at <= :now
                            UNION ALL
                            SELECT 'USED', -points_discount::int, NULL, created_at, NULL
                            FROM checkouts WHERE customer_keycloak_sub = :sub AND points_discount > 0
                        ) entries
                        ORDER BY at DESC, kind
                        LIMIT :limit
                        """)
                .param("sub", customerKeycloakSub)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .query((rs, rowNum) -> new Entry(
                        Kind.valueOf(rs.getString("kind")),
                        rs.getInt("points"),
                        rs.getObject("order_id", UUID.class),
                        JdbcTimestamps.instant(rs, "at"),
                        rs.getObject("expires_at") == null ? null : JdbcTimestamps.instant(rs, "expires_at")))
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean take(UUID checkoutId, String customerKeycloakSub, int points, Instant now) {
        // Always in the same order, so two checkouts of a customer cannot deadlock
        List<Lot> lots = jdbcClient
                .sql("SELECT id, remaining, expires_at" + USABLE + "ORDER BY expires_at, id FOR UPDATE")
                .param("sub", customerKeycloakSub)
                .param("now", JdbcTimestamps.toUtc(now))
                .query((rs, rowNum) -> new Lot(
                        rs.getObject("id", UUID.class),
                        rs.getInt("remaining"),
                        JdbcTimestamps.instant(rs, "expires_at")))
                .list();
        int missing = points;
        Instant lastExpiry = now;
        for (Lot lot : lots) {
            if (missing == 0) {
                break;
            }
            int taken = Math.min(missing, lot.remaining());
            jdbcClient
                    .sql("UPDATE point_lots SET remaining = remaining - :taken WHERE id = :id")
                    .param("taken", taken)
                    .param("id", lot.id())
                    .update();
            missing -= taken;
            lastExpiry = lot.expiresAt();
        }
        if (missing > 0) {
            return false;
        }
        jdbcClient
                .sql("UPDATE checkouts SET points_expire_at = :expiresAt WHERE id = :id")
                .param("expiresAt", JdbcTimestamps.toUtc(lastExpiry))
                .param("id", checkoutId)
                .update();
        return true;
    }

    @Override
    public void addEarned(UUID orderId, int points, Instant now, Instant expiresAt) {
        add(Kind.EARNED, orderId, points, now, expiresAt, ":expiresAt");
    }

    @Override
    public void giveBack(UUID orderId, int points, Instant now, Instant minExpiresAt) {
        add(Kind.RETURNED, orderId, points, now, minExpiresAt, "greatest(c.points_expire_at, :expiresAt)");
    }

    private void add(Kind kind, UUID orderId, int points, Instant now, Instant expiresAt, String expiry) {
        jdbcClient
                .sql("""
                        INSERT INTO point_lots
                            (id, customer_keycloak_sub, order_id, kind, points, remaining, created_at, expires_at)
                        SELECT gen_random_uuid(), o.customer_keycloak_sub, o.id, :kind, :points, :points, :now, %s
                        FROM orders o JOIN checkouts c ON c.id = o.checkout_id
                        WHERE o.id = :orderId
                        """.formatted(expiry))
                .param("kind", kind.name())
                .param("points", points)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("expiresAt", JdbcTimestamps.toUtc(expiresAt))
                .param("orderId", orderId)
                .update();
    }
}
