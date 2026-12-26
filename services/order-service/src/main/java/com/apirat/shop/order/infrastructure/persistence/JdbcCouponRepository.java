package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.CouponRepository;
import com.apirat.shop.order.domain.model.Coupon;
import com.apirat.shop.order.domain.model.CouponIssuer;
import com.apirat.shop.order.domain.model.CouponScope;
import com.apirat.shop.order.domain.model.CouponSelection;
import com.apirat.shop.order.domain.model.CouponType;
import com.apirat.shop.order.domain.model.DiscountKind;
import com.apirat.shop.order.domain.model.MemberTier;
import com.apirat.shop.order.domain.model.Membership;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCouponRepository implements CouponRepository {

    static final String SELECT = """
            SELECT id, code, issuer, scope, shop_id, seller_keycloak_sub, type, discount_kind, discount_value,
                   min_spend, max_discount, min_tier, starts_at, expires_at, usage_limit, per_customer_limit,
                   used_count, active, created_at
            FROM coupons
            """;

    private final JdbcClient jdbcClient;

    public JdbcCouponRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(Coupon coupon) {
        return jdbcClient
                        .sql("""
                        INSERT INTO coupons
                            (id, code, issuer, scope, shop_id, seller_keycloak_sub, type, discount_kind,
                             discount_value, min_spend, max_discount, min_tier, starts_at, expires_at, usage_limit,
                             per_customer_limit, used_count, active, created_at, updated_at)
                        VALUES (:id, :code, :issuer, :scope, :shopId, :sellerSub, :type, :kind,
                                :value, :minSpend, :maxDiscount, :minTier, :startsAt, :expiresAt, :usageLimit,
                                :perCustomerLimit, :usedCount, :active, :now, :now)
                        ON CONFLICT (code) DO NOTHING
                        """)
                        .param("id", coupon.id())
                        .param("code", coupon.code())
                        .param("issuer", coupon.issuer().name())
                        .param("scope", coupon.scope().name())
                        .param("shopId", coupon.shopId())
                        .param("sellerSub", coupon.sellerKeycloakSub())
                        .param("type", coupon.type().name())
                        .param("kind", coupon.discountKind().name())
                        .param("value", coupon.discountValue())
                        .param("minSpend", coupon.minSpend())
                        .param("maxDiscount", coupon.maxDiscount())
                        .param(
                                "minTier",
                                coupon.minTier() == null
                                        ? null
                                        : coupon.minTier().name())
                        .param(
                                "startsAt",
                                coupon.startsAt() == null ? null : JdbcTimestamps.toUtc(coupon.startsAt()),
                                Types.TIMESTAMP_WITH_TIMEZONE)
                        .param("expiresAt", JdbcTimestamps.toUtc(coupon.expiresAt()))
                        .param("usageLimit", coupon.usageLimit())
                        .param("perCustomerLimit", coupon.perCustomerLimit(), Types.INTEGER)
                        .param("usedCount", coupon.usedCount())
                        .param("active", coupon.active())
                        .param("now", JdbcTimestamps.toUtc(coupon.createdAt()))
                        .update()
                == 1;
    }

    @Override
    public Optional<Coupon> findById(UUID id) {
        return jdbcClient
                .sql(SELECT + "WHERE id = :id")
                .param("id", id)
                .query(JdbcCouponRepository::mapCoupon)
                .optional();
    }

    @Override
    public List<Coupon> findByCodes(Collection<String> codes) {
        if (codes.isEmpty()) {
            return List.of();
        }
        return jdbcClient
                .sql(SELECT + "WHERE code IN (:codes)")
                .param("codes", codes)
                .query(JdbcCouponRepository::mapCoupon)
                .list();
    }

    @Override
    public List<Coupon> findUsable(Collection<UUID> shopIds, Instant now) {
        return jdbcClient
                .sql(SELECT + """
                        WHERE active AND expires_at > :now AND used_count < usage_limit
                          AND (starts_at IS NULL OR starts_at <= :now)
                          AND (issuer = 'PLATFORM' OR shop_id = ANY (:shopIds))
                        ORDER BY expires_at, code
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("shopIds", shopIds.toArray(UUID[]::new))
                .query(JdbcCouponRepository::mapCoupon)
                .list();
    }

    @Override
    public Set<UUID> findUsedUpBy(String customerKeycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT c.id
                        FROM checkouts
                        JOIN checkout_coupons used ON used.checkout_id = checkouts.id
                        JOIN coupons c ON c.id = used.coupon_id
                        WHERE checkouts.customer_keycloak_sub = :sub AND used.returned_at IS NULL
                          AND c.per_customer_limit IS NOT NULL
                        GROUP BY c.id
                        HAVING count(*) >= c.per_customer_limit
                        """)
                .param("sub", customerKeycloakSub)
                .query(UUID.class)
                .set();
    }

    @Override
    public List<Coupon> findPlatformCoupons() {
        return jdbcClient
                .sql(SELECT + "WHERE issuer = 'PLATFORM' ORDER BY created_at DESC, id")
                .query(JdbcCouponRepository::mapCoupon)
                .list();
    }

    @Override
    public List<Coupon> findBySeller(String sellerKeycloakSub) {
        return jdbcClient
                .sql(SELECT + "WHERE seller_keycloak_sub = :sub ORDER BY created_at DESC, id")
                .param("sub", sellerKeycloakSub)
                .query(JdbcCouponRepository::mapCoupon)
                .list();
    }

    @Override
    public void setActive(UUID id, boolean active, Instant now) {
        jdbcClient
                .sql("UPDATE coupons SET active = :active, updated_at = :now WHERE id = :id")
                .param("active", active)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update();
    }

    @Override
    public int countMemberCoupons(String customerKeycloakSub, Instant periodStart) {
        return jdbcClient
                .sql("""
                        SELECT used FROM member_coupon_quotas
                        WHERE customer_keycloak_sub = :sub AND period_start = :periodStart
                        """)
                .param("sub", customerKeycloakSub)
                .param("periodStart", JdbcTimestamps.toUtc(periodStart))
                .query(Integer.class)
                .optional()
                .orElse(0);
    }

    @Override
    public boolean takeMemberQuota(String customerKeycloakSub, Membership membership, int uses) {
        return jdbcClient
                        .sql("""
                        INSERT INTO member_coupon_quotas AS quota (customer_keycloak_sub, period_start, used)
                        SELECT :sub, :periodStart, :uses WHERE :uses <= :limit
                        ON CONFLICT (customer_keycloak_sub, period_start) DO UPDATE SET used = quota.used + :uses
                            WHERE quota.used + :uses <= :limit
                        """)
                        .param("sub", customerKeycloakSub)
                        .param("periodStart", JdbcTimestamps.toUtc(membership.periodStart()))
                        .param("uses", uses)
                        .param("limit", membership.monthlyQuota())
                        .update()
                == 1;
    }

    @Override
    public boolean redeem(UUID checkoutId, CouponSelection.Applied applied, Instant quotaPeriodStart, Instant now) {
        UUID couponId = applied.coupon().id();
        boolean taken = jdbcClient
                        .sql("""
                        UPDATE coupons SET used_count = used_count + 1, updated_at = :now
                        WHERE id = :id AND active AND expires_at > :now AND used_count < usage_limit
                          AND (starts_at IS NULL OR starts_at <= :now)
                        """)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", couponId)
                        .update()
                == 1;
        // The update above locked the coupon, so another checkout of this customer is either counted here or waits
        return taken
                && jdbcClient
                                .sql("""
                        INSERT INTO checkout_coupons (checkout_id, coupon_id, type, discount, quota_period_start)
                        SELECT placed.id, coupons.id, :type, :discount, :quotaPeriodStart
                        FROM checkouts placed, coupons
                        WHERE placed.id = :checkoutId AND coupons.id = :couponId
                          AND (coupons.per_customer_limit IS NULL OR coupons.per_customer_limit > (
                              SELECT count(*)
                              FROM checkouts earlier JOIN checkout_coupons used ON used.checkout_id = earlier.id
                              WHERE earlier.customer_keycloak_sub = placed.customer_keycloak_sub
                                AND used.coupon_id = :couponId AND used.returned_at IS NULL))
                        """)
                                .param("checkoutId", checkoutId)
                                .param("couponId", couponId)
                                .param("type", applied.coupon().type().name())
                                .param("discount", applied.discount())
                                .param(
                                        "quotaPeriodStart",
                                        quotaPeriodStart == null ? null : JdbcTimestamps.toUtc(quotaPeriodStart),
                                        Types.TIMESTAMP_WITH_TIMEZONE)
                                .update()
                        == 1;
    }

    @Override
    public void returnUses(UUID checkoutId, Instant now) {
        // When the last two orders are cancelled at the same time, the second one waits here and then sees both
        jdbcClient
                .sql("SELECT id FROM checkouts WHERE id = :id FOR UPDATE")
                .param("id", checkoutId)
                .query(UUID.class)
                .single();
        // Quota first, then by coupon id: the order in which checkouts take them, so the two can never deadlock
        List<UUID> returnable = jdbcClient
                .sql("""
                        SELECT c.id
                        FROM checkout_coupons used JOIN coupons c ON c.id = used.coupon_id
                        WHERE used.checkout_id = :id AND used.returned_at IS NULL AND c.expires_at > :now
                          AND NOT EXISTS (
                              SELECT 1 FROM orders WHERE checkout_id = :id AND status <> 'CANCELLED')
                        ORDER BY c.id
                        """)
                .param("id", checkoutId)
                .param("now", JdbcTimestamps.toUtc(now))
                .query(UUID.class)
                .list();
        if (returnable.isEmpty()) {
            return;
        }
        jdbcClient
                .sql("""
                        UPDATE member_coupon_quotas quota SET used = quota.used - returned.uses
                        FROM (
                            SELECT c.customer_keycloak_sub, used.quota_period_start, count(*) AS uses
                            FROM checkout_coupons used JOIN checkouts c ON c.id = used.checkout_id
                            WHERE used.checkout_id = :id AND used.coupon_id IN (:couponIds)
                              AND used.quota_period_start IS NOT NULL
                            GROUP BY c.customer_keycloak_sub, used.quota_period_start
                        ) returned
                        WHERE quota.customer_keycloak_sub = returned.customer_keycloak_sub
                          AND quota.period_start = returned.quota_period_start
                        """)
                .param("id", checkoutId)
                .param("couponIds", returnable)
                .update();
        for (UUID couponId : returnable) {
            jdbcClient
                    .sql("UPDATE coupons SET used_count = used_count - 1, updated_at = :now WHERE id = :id")
                    .param("now", JdbcTimestamps.toUtc(now))
                    .param("id", couponId)
                    .update();
            jdbcClient
                    .sql("""
                            UPDATE checkout_coupons SET returned_at = :now
                            WHERE checkout_id = :checkoutId AND coupon_id = :couponId
                            """)
                    .param("now", JdbcTimestamps.toUtc(now))
                    .param("checkoutId", checkoutId)
                    .param("couponId", couponId)
                    .update();
        }
    }

    static Coupon mapCoupon(ResultSet rs, int rowNum) throws SQLException {
        String minTier = rs.getString("min_tier");
        return new Coupon(
                rs.getObject("id", UUID.class),
                rs.getString("code"),
                CouponIssuer.valueOf(rs.getString("issuer")),
                CouponScope.valueOf(rs.getString("scope")),
                rs.getObject("shop_id", UUID.class),
                rs.getString("seller_keycloak_sub"),
                CouponType.valueOf(rs.getString("type")),
                DiscountKind.valueOf(rs.getString("discount_kind")),
                rs.getBigDecimal("discount_value"),
                rs.getBigDecimal("min_spend"),
                rs.getBigDecimal("max_discount"),
                minTier == null ? null : MemberTier.valueOf(minTier),
                rs.getObject("starts_at") == null ? null : JdbcTimestamps.instant(rs, "starts_at"),
                JdbcTimestamps.instant(rs, "expires_at"),
                rs.getInt("usage_limit"),
                rs.getObject("per_customer_limit", Integer.class),
                rs.getInt("used_count"),
                rs.getBoolean("active"),
                JdbcTimestamps.instant(rs, "created_at"));
    }
}
