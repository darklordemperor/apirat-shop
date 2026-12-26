package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.CollectedCouponRepository;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCollectedCouponRepository implements CollectedCouponRepository {

    private final JdbcClient jdbcClient;

    public JdbcCollectedCouponRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean add(String customerKeycloakSub, UUID couponId, int limit, Instant now) {
        // Two requests at the same moment can exceed the limit by one, which harms nobody
        jdbcClient
                .sql("""
                        INSERT INTO collected_coupons (customer_keycloak_sub, coupon_id, collected_at)
                        SELECT :sub, :couponId, :now
                        WHERE (SELECT count(*) FROM collected_coupons WHERE customer_keycloak_sub = :sub) < :limit
                        ON CONFLICT DO NOTHING
                        """)
                .param("sub", customerKeycloakSub)
                .param("couponId", couponId)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("limit", limit)
                .update();
        return jdbcClient
                .sql("""
                        SELECT EXISTS (SELECT 1 FROM collected_coupons
                                       WHERE customer_keycloak_sub = :sub AND coupon_id = :couponId)
                        """)
                .param("sub", customerKeycloakSub)
                .param("couponId", couponId)
                .query(Boolean.class)
                .single();
    }

    @Override
    public void remove(String customerKeycloakSub, UUID couponId) {
        jdbcClient
                .sql("DELETE FROM collected_coupons WHERE customer_keycloak_sub = :sub AND coupon_id = :couponId")
                .param("sub", customerKeycloakSub)
                .param("couponId", couponId)
                .update();
    }

    @Override
    public List<Coupon> find(String customerKeycloakSub, Instant now) {
        return jdbcClient
                .sql(JdbcCouponRepository.SELECT + """
                        WHERE expires_at > :now AND id IN (
                            SELECT coupon_id FROM collected_coupons WHERE customer_keycloak_sub = :sub)
                        ORDER BY expires_at, code
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("sub", customerKeycloakSub)
                .query(JdbcCouponRepository::mapCoupon)
                .list();
    }

    @Override
    public List<Expiring> takeExpiring(Instant now, Instant until, int limit) {
        return jdbcClient
                .sql("""
                        WITH due AS (
                            SELECT mine.customer_keycloak_sub, mine.coupon_id
                            FROM collected_coupons mine JOIN coupons c ON c.id = mine.coupon_id
                            WHERE mine.told_at IS NULL AND c.active AND c.used_count < c.usage_limit
                              AND c.expires_at > :now AND c.expires_at <= :until
                              AND mine.collected_at < c.expires_at - (CAST(:until AS TIMESTAMPTZ) - CAST(:now AS TIMESTAMPTZ))
                              AND NOT EXISTS (
                                  SELECT 1 FROM checkouts k JOIN checkout_coupons used ON used.checkout_id = k.id
                                  WHERE k.customer_keycloak_sub = mine.customer_keycloak_sub
                                    AND used.coupon_id = mine.coupon_id AND used.returned_at IS NULL)
                            ORDER BY c.expires_at
                            LIMIT :limit
                            FOR UPDATE OF mine SKIP LOCKED
                        )
                        UPDATE collected_coupons mine SET told_at = :now
                        FROM due JOIN coupons c ON c.id = due.coupon_id
                        WHERE mine.customer_keycloak_sub = due.customer_keycloak_sub AND mine.coupon_id = due.coupon_id
                        RETURNING mine.customer_keycloak_sub, c.code, c.expires_at
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("until", JdbcTimestamps.toUtc(until))
                .param("limit", limit)
                .query((rs, rowNum) -> new Expiring(
                        rs.getString("customer_keycloak_sub"),
                        rs.getString("code"),
                        JdbcTimestamps.instant(rs, "expires_at")))
                .list();
    }

    @Override
    public void deleteExpired(Instant now) {
        jdbcClient.sql("""
                        DELETE FROM collected_coupons WHERE coupon_id IN (SELECT id FROM coupons WHERE expires_at <= :now)
                        """).param("now", JdbcTimestamps.toUtc(now)).update();
    }
}
