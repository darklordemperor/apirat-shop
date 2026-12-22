package com.apirat.shop.payment.infrastructure.persistence;

import com.apirat.shop.payment.application.port.PaymentRepository;
import com.apirat.shop.payment.domain.model.Payment;
import com.apirat.shop.payment.domain.model.PaymentStatus;
import com.apirat.shop.payment.domain.model.SimulatedOutcome;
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
        jdbcClient.sql("""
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
        return find(checkoutId, "");
    }

    @Override
    public Optional<Payment> lockByCheckout(UUID checkoutId) {
        return find(checkoutId, " FOR UPDATE");
    }

    private Optional<Payment> find(UUID checkoutId, String lockClause) {
        return jdbcClient.sql("""
                        SELECT id, checkout_id, customer_keycloak_sub, amount, status, expires_at
                        FROM payments WHERE checkout_id = :checkoutId
                        """ + lockClause)
                .param("checkoutId", checkoutId)
                .query((rs, rowNum) -> new Payment(
                        rs.getObject("id", UUID.class),
                        rs.getObject("checkout_id", UUID.class),
                        rs.getString("customer_keycloak_sub"),
                        rs.getBigDecimal("amount"),
                        PaymentStatus.valueOf(rs.getString("status")),
                        JdbcTimestamps.instant(rs, "expires_at")))
                .optional();
    }

    @Override
    public void updateStatus(Payment payment, Instant updatedAt) {
        jdbcClient.sql("UPDATE payments SET status = :status, updated_at = :now WHERE id = :id")
                .param("status", payment.status().name())
                .param("now", JdbcTimestamps.toUtc(updatedAt))
                .param("id", payment.id())
                .update();
    }

    @Override
    public Optional<SimulatedOutcome> findAttempt(UUID paymentId, String idempotencyKey) {
        return jdbcClient.sql("""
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
        jdbcClient.sql("""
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
