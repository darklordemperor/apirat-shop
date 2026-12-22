package com.apirat.shop.payment.infrastructure.persistence;

import com.apirat.shop.payment.application.port.RefundRepository;
import com.apirat.shop.payment.domain.model.Refund;
import com.apirat.shop.payment.domain.model.RefundStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcRefundRepository implements RefundRepository {

    private final JdbcClient jdbcClient;

    public JdbcRefundRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public boolean insert(Refund refund, Instant createdAt) {
        return jdbcClient.sql("""
                        INSERT INTO refunds (id, payment_id, order_id, amount, status, created_at, updated_at)
                        VALUES (:id, :paymentId, :orderId, :amount, :status, :now, :now)
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                .param("id", refund.id())
                .param("paymentId", refund.paymentId())
                .param("orderId", refund.orderId())
                .param("amount", refund.amount())
                .param("status", refund.status().name())
                .param("now", JdbcTimestamps.toUtc(createdAt))
                .update() == 1;
    }

    @Override
    public Optional<Refund> findByOrder(UUID orderId) {
        return jdbcClient.sql("SELECT id, payment_id, order_id, amount, status FROM refunds WHERE order_id = :id")
                .param("id", orderId)
                .query((rs, rowNum) -> new Refund(
                        rs.getObject("id", UUID.class),
                        rs.getObject("payment_id", UUID.class),
                        rs.getObject("order_id", UUID.class),
                        rs.getBigDecimal("amount"),
                        RefundStatus.valueOf(rs.getString("status"))))
                .optional();
    }

    @Override
    public void updateStatus(Refund refund, Instant updatedAt) {
        jdbcClient.sql("UPDATE refunds SET status = :status, updated_at = :now WHERE id = :id")
                .param("status", refund.status().name())
                .param("now", JdbcTimestamps.toUtc(updatedAt))
                .param("id", refund.id())
                .update();
    }

    @Override
    public Optional<SimulatedOutcome> findAttempt(UUID refundId, String idempotencyKey) {
        return jdbcClient.sql("""
                        SELECT outcome FROM refund_attempts
                        WHERE refund_id = :refundId AND idempotency_key = :key
                        """)
                .param("refundId", refundId)
                .param("key", idempotencyKey)
                .query(String.class)
                .optional()
                .map(SimulatedOutcome::valueOf);
    }

    @Override
    public void insertAttempt(UUID refundId, String idempotencyKey, SimulatedOutcome outcome, Instant createdAt) {
        jdbcClient.sql("""
                        INSERT INTO refund_attempts (refund_id, idempotency_key, outcome, created_at)
                        VALUES (:refundId, :key, :outcome, :now)
                        """)
                .param("refundId", refundId)
                .param("key", idempotencyKey)
                .param("outcome", outcome.name())
                .param("now", JdbcTimestamps.toUtc(createdAt))
                .update();
    }
}
