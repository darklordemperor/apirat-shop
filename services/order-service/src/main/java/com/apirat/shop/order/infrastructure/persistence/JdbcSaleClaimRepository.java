package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.SaleClaimRepository;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class JdbcSaleClaimRepository implements SaleClaimRepository {

    private final JdbcClient jdbcClient;

    public JdbcSaleClaimRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Quota claim(UUID orderId, UUID productId, Instant saleStartsAt, int quantity) {
        Quota quota = jdbcClient
                .sql("""
                        INSERT INTO sale_quotas AS quota (product_id, sale_starts_at, claimed, revision)
                        VALUES (:productId, :startsAt, :quantity, 1)
                        ON CONFLICT (product_id, sale_starts_at) DO UPDATE
                            SET claimed = quota.claimed + EXCLUDED.claimed, revision = quota.revision + 1
                        RETURNING product_id, sale_starts_at, claimed, revision
                        """)
                .param("productId", productId)
                .param("startsAt", JdbcTimestamps.toUtc(saleStartsAt))
                .param("quantity", quantity)
                .query(JdbcSaleClaimRepository::mapQuota)
                .single();
        jdbcClient
                .sql("""
                        INSERT INTO sale_claims (order_id, product_id, sale_starts_at, quantity)
                        VALUES (:orderId, :productId, :startsAt, :quantity)
                        """)
                .param("orderId", orderId)
                .param("productId", productId)
                .param("startsAt", JdbcTimestamps.toUtc(saleStartsAt))
                .param("quantity", quantity)
                .update();
        return quota;
    }

    @Override
    public int countOf(String customerKeycloakSub, UUID productId, Instant saleStartsAt) {
        return jdbcClient
                .sql("""
                        SELECT coalesce(sum(c.quantity), 0)
                        FROM sale_claims c JOIN orders o ON o.id = c.order_id
                        WHERE c.product_id = :productId AND c.sale_starts_at = :startsAt AND c.released_at IS NULL
                          AND o.customer_keycloak_sub = :sub
                        """)
                .param("productId", productId)
                .param("startsAt", JdbcTimestamps.toUtc(saleStartsAt))
                .param("sub", customerKeycloakSub)
                .query(Integer.class)
                .single();
    }

    @Override
    public List<Quota> release(Collection<UUID> orderIds, Instant now) {
        List<Claim> released = jdbcClient
                .sql("""
                        WITH released AS (
                            UPDATE sale_claims SET released_at = :now
                            WHERE order_id IN (:orderIds) AND released_at IS NULL
                            RETURNING product_id, sale_starts_at, quantity
                        )
                        SELECT product_id, sale_starts_at, sum(quantity) AS quantity FROM released
                        GROUP BY product_id, sale_starts_at
                        ORDER BY CAST(product_id AS TEXT)
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("orderIds", orderIds)
                .query((rs, row) -> new Claim(
                        rs.getObject("product_id", UUID.class),
                        JdbcTimestamps.instant(rs, "sale_starts_at"),
                        rs.getInt("quantity")))
                .list();
        // One by one in this order: that of the checkouts that take them, so the two can never deadlock
        return released.stream()
                .map(claim -> jdbcClient
                        .sql("""
                                UPDATE sale_quotas SET claimed = claimed - :quantity, revision = revision + 1
                                WHERE product_id = :productId AND sale_starts_at = :startsAt
                                RETURNING product_id, sale_starts_at, claimed, revision
                                """)
                        .param("quantity", claim.quantity())
                        .param("productId", claim.productId())
                        .param("startsAt", JdbcTimestamps.toUtc(claim.saleStartsAt()))
                        .query(JdbcSaleClaimRepository::mapQuota)
                        .single())
                .toList();
    }

    private static Quota mapQuota(ResultSet rs, int row) throws SQLException {
        return new Quota(
                rs.getObject("product_id", UUID.class),
                JdbcTimestamps.instant(rs, "sale_starts_at"),
                rs.getInt("claimed"),
                rs.getLong("revision"));
    }

    private record Claim(UUID productId, Instant saleStartsAt, int quantity) {}
}
