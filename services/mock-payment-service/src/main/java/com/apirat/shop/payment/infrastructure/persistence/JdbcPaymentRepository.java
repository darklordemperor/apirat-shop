package com.apirat.shop.payment.infrastructure.persistence;

import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcPaymentRepository implements PaymentRepository {

    private final JdbcClient jdbcClient;

    public JdbcPaymentRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void insert(Payment payment, Instant createdAt) {
        jdbcClient
                .sql("""
                        INSERT INTO payments
                            (id, checkout_id, customer_keycloak_sub, amount, status, expires_at, created_at, updated_at)
                        VALUES (:id, :checkoutId, :sub, :amount, :status, :expiresAt, :now, :now)
                        ON CONFLICT (checkout_id) DO NOTHING
                        """)
                .param("id", payment.id())
                .param("checkoutId", payment.checkoutId())
                .param("sub", payment.customerKeycloakSub())
                .param("amount", payment.amount())
                .param("status", payment.status().name())
                .param("expiresAt", JdbcTimestamps.toUtc(payment.expiresAt()))
                .param("now", JdbcTimestamps.toUtc(createdAt))
                .update();
    }

    @Override
    public Optional<Payment> findByCheckout(UUID checkoutId) {
        return find("checkout_id = :id", checkoutId);
    }

    @Override
    public Optional<Payment> lockByCheckout(UUID checkoutId) {
        return find("checkout_id = :id FOR UPDATE", checkoutId);
    }

    @Override
    public Optional<Payment> lockByRefundedOrder(UUID orderId) {
        return find("id = (SELECT payment_id FROM refunds WHERE order_id = :id) FOR UPDATE", orderId);
    }

    private Optional<Payment> find(String condition, UUID id) {
        return jdbcClient
                .sql("""
                        SELECT id, checkout_id, customer_keycloak_sub, amount, refunded_amount, status, expires_at,
                               from_wallet
                        FROM payments WHERE\s
                        """ + condition)
                .param("id", id)
                .query((rs, rowNum) -> new Payment(
                        rs.getObject("id", UUID.class),
                        rs.getObject("checkout_id", UUID.class),
                        rs.getString("customer_keycloak_sub"),
                        rs.getBigDecimal("amount"),
                        rs.getBigDecimal("refunded_amount"),
                        PaymentStatus.valueOf(rs.getString("status")),
                        JdbcTimestamps.instant(rs, "expires_at"),
                        rs.getBoolean("from_wallet")))
                .optional();
    }

    @Override
    public boolean insertCash(UUID orderId, UUID paymentId, BigDecimal amount, Instant collectedAt) {
        return jdbcClient
                        .sql("""
                        INSERT INTO cash_collections (order_id, payment_id, amount, collected_at)
                        VALUES (:orderId, :paymentId, :amount, :collectedAt)
                        ON CONFLICT (order_id) DO NOTHING
                        """)
                        .param("orderId", orderId)
                        .param("paymentId", paymentId)
                        .param("amount", amount)
                        .param("collectedAt", JdbcTimestamps.toUtc(collectedAt))
                        .update()
                == 1;
    }

    @Override
    public void updateStatus(Payment payment, Instant updatedAt) {
        jdbcClient
                .sql("""
                        UPDATE payments SET status = :status, amount = :amount, refunded_amount = :refunded,
                               from_wallet = :fromWallet, updated_at = :now
                        WHERE id = :id
                        """)
                .param("status", payment.status().name())
                .param("amount", payment.amount())
                .param("refunded", payment.refundedAmount())
                .param("fromWallet", payment.fromWallet())
                .param("now", JdbcTimestamps.toUtc(updatedAt))
                .param("id", payment.id())
                .update();
    }

    @Override
    public Optional<SimulatedOutcome> findAttempt(UUID paymentId, String idempotencyKey) {
        return jdbcClient
                .sql("""
                        SELECT outcome FROM payment_attempts
                        WHERE payment_id = :paymentId AND idempotency_key = :key
                        """)
                .param("paymentId", paymentId)
                .param("key", idempotencyKey)
                .query(String.class)
                .optional()
                .map(SimulatedOutcome::valueOf);
    }

    @Override
    public void insertAttempt(UUID paymentId, String idempotencyKey, SimulatedOutcome outcome, Instant createdAt) {
        jdbcClient
                .sql("""
                        INSERT INTO payment_attempts (payment_id, idempotency_key, outcome, created_at)
                        VALUES (:paymentId, :key, :outcome, :now)
                        """)
                .param("paymentId", paymentId)
                .param("key", idempotencyKey)
                .param("outcome", outcome.name())
                .param("now", JdbcTimestamps.toUtc(createdAt))
                .update();
    }
}
