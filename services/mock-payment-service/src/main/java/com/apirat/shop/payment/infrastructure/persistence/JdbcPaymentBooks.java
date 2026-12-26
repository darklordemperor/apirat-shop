package com.apirat.shop.payment.infrastructure.persistence;

import com.apirat.shop.payment.application.port.PaymentBooks;
import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.RefundStatus;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPaymentBooks implements PaymentBooks {

    private final JdbcClient jdbcClient;

    public JdbcPaymentBooks(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Map<UUID, Charged> findPayments(Collection<UUID> checkoutIds) {
        return byId(
                checkoutIds,
                """
                SELECT checkout_id AS id, amount, status, updated_at FROM payments WHERE checkout_id IN (:ids)
                """,
                (rs, rowNum) -> new Charged(
                        rs.getBigDecimal("amount"),
                        PaymentStatus.valueOf(rs.getString("status")),
                        JdbcTimestamps.instant(rs, "updated_at")));
    }

    @Override
    public Map<UUID, PaidBack> findRefunds(Collection<UUID> orderIds) {
        return byId(
                orderIds,
                "SELECT order_id AS id, amount, status, updated_at FROM refunds WHERE order_id IN (:ids)",
                (rs, rowNum) -> new PaidBack(
                        rs.getBigDecimal("amount"),
                        RefundStatus.valueOf(rs.getString("status")),
                        JdbcTimestamps.instant(rs, "updated_at")));
    }

    @Override
    public Map<UUID, Sold> findSales(Collection<UUID> orderIds) {
        return byId(
                orderIds,
                """
                SELECT reference_id AS id, amount + coalesce(commission, 0) AS amount, created_at
                FROM wallet_entries WHERE kind = 'SALE' AND reference_id IN (:ids)
                """,
                (rs, rowNum) -> new Sold(rs.getBigDecimal("amount"), JdbcTimestamps.instant(rs, "created_at")));
    }

    private <T> Map<UUID, T> byId(Collection<UUID> ids, String sql, RowMapper<T> mapper) {
        Map<UUID, T> found = new HashMap<>();
        if (!ids.isEmpty()) {
            jdbcClient.sql(sql).param("ids", ids).query(rs -> {
                found.put(rs.getObject("id", UUID.class), mapper.mapRow(rs, 0));
            });
        }
        return found;
    }
}
