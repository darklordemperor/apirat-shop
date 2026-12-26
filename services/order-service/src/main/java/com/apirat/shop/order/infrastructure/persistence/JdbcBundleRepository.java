package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.BundleRepository;
import com.apirat.shop.order.domain.model.Bundle;
import com.apirat.shop.order.domain.model.BundleKind;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcBundleRepository implements BundleRepository {

    private static final String COLUMNS = """
            b.id, b.shop_id, b.seller_keycloak_sub, b.name, b.kind, b.product_ids, b.min_quantity, b.percent,
            b.starts_at, b.expires_at, b.active, b.created_at
            """;

    private final JdbcClient jdbcClient;

    public JdbcBundleRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(Bundle bundle, int limit) {
        return jdbcClient
                        .sql("""
                        INSERT INTO bundles
                            (id, shop_id, seller_keycloak_sub, name, kind, product_ids, min_quantity, percent, starts_at,
                             expires_at, active, created_at, updated_at)
                        SELECT :id, :shopId, :sellerSub, :name, :kind, :productIds, :minQuantity, :percent, :startsAt,
                               :expiresAt, :active, :now, :now
                        WHERE (SELECT count(*) FROM bundles WHERE shop_id = :shopId AND expires_at > :now) < :limit
                        """)
                        .param("id", bundle.id())
                        .param("shopId", bundle.shopId())
                        .param("sellerSub", bundle.sellerKeycloakSub())
                        .param("name", bundle.name())
                        .param("kind", bundle.kind().name())
                        .param("productIds", bundle.productIds().toArray(UUID[]::new))
                        .param("minQuantity", bundle.minQuantity(), Types.INTEGER)
                        .param("percent", bundle.percent())
                        .param(
                                "startsAt",
                                bundle.startsAt() == null ? null : JdbcTimestamps.toUtc(bundle.startsAt()),
                                Types.TIMESTAMP_WITH_TIMEZONE)
                        .param("expiresAt", JdbcTimestamps.toUtc(bundle.expiresAt()))
                        .param("active", bundle.active())
                        .param("now", JdbcTimestamps.toUtc(bundle.createdAt()))
                        .param("limit", limit)
                        .update()
                == 1;
    }

    @Override
    public List<Bundle> findRunning(Collection<UUID> shopIds, Instant now) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                        FROM bundles b
                        WHERE b.active AND b.shop_id = ANY (:shopIds) AND b.expires_at > :now
                          AND (b.starts_at IS NULL OR b.starts_at <= :now)
                        ORDER BY b.percent DESC, b.id
                        """)
                .param("shopIds", shopIds.toArray(UUID[]::new))
                .param("now", JdbcTimestamps.toUtc(now))
                .query(this::mapBundle)
                .list();
    }

    @Override
    public List<BundleUse> findBySeller(String sellerKeycloakSub) {
        return jdbcClient
                .sql("SELECT " + COLUMNS + """
                        , used.orders, used.discount
                        FROM bundles b
                        CROSS JOIN LATERAL (
                            SELECT count(DISTINCT o.id) AS orders, coalesce(sum(i.discount), 0) AS discount
                            FROM order_items i JOIN orders o ON o.id = i.order_id
                            WHERE i.bundle_id = b.id
                              AND o.status NOT IN ('PENDING_STOCK', 'PENDING_PAYMENT', 'CANCELLED', 'RETURNED')
                        ) used
                        WHERE b.seller_keycloak_sub = :sub
                        ORDER BY b.created_at DESC, b.id
                        """)
                .param("sub", sellerKeycloakSub)
                .query((rs, rowNum) ->
                        new BundleUse(mapBundle(rs, rowNum), rs.getInt("orders"), rs.getBigDecimal("discount")))
                .list();
    }

    @Override
    public boolean setActive(UUID id, String sellerKeycloakSub, boolean active, Instant now) {
        return jdbcClient
                        .sql("""
                        UPDATE bundles SET active = :active, updated_at = :now
                        WHERE id = :id AND seller_keycloak_sub = :sub
                        """)
                        .param("active", active)
                        .param("now", JdbcTimestamps.toUtc(now))
                        .param("id", id)
                        .param("sub", sellerKeycloakSub)
                        .update()
                == 1;
    }

    private Bundle mapBundle(ResultSet rs, int rowNum) throws SQLException {
        return new Bundle(
                rs.getObject("id", UUID.class),
                rs.getObject("shop_id", UUID.class),
                rs.getString("seller_keycloak_sub"),
                rs.getString("name"),
                BundleKind.valueOf(rs.getString("kind")),
                List.of((UUID[]) rs.getArray("product_ids").getArray()),
                rs.getObject("min_quantity", Integer.class),
                rs.getInt("percent"),
                rs.getTimestamp("starts_at") == null ? null : JdbcTimestamps.instant(rs, "starts_at"),
                JdbcTimestamps.instant(rs, "expires_at"),
                rs.getBoolean("active"),
                JdbcTimestamps.instant(rs, "created_at"));
    }
}
