package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.user.application.port.OrderEmailQueue;
import com.apirat.shop.user.domain.model.OrderEmail;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class JdbcOrderEmailQueue implements OrderEmailQueue {

    private final JdbcClient jdbcClient;

    public JdbcOrderEmailQueue(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void add(OrderEmail email) {
        jdbcClient
                .sql("""
                        INSERT INTO waiting_emails (id, recipient_keycloak_sub, kind, order_id, shop_name, product_name,
                                                    other_products, amount, created_at, next_attempt_at)
                        VALUES (:id, :recipient, :kind, :orderId, :shopName, :productName, :otherProducts, :amount,
                                :createdAt, :createdAt)
                        """)
                .param("id", email.id())
                .param("recipient", email.recipientKeycloakSub())
                .param("kind", email.kind().name())
                .param("orderId", email.orderId())
                .param("shopName", email.shopName())
                .param("productName", email.productName())
                .param("otherProducts", email.otherProducts())
                .param("amount", email.amount())
                .param("createdAt", JdbcTimestamps.toUtc(email.createdAt()))
                .update();
    }

    @Override
    public Optional<OrderEmail> lockNextDue(Instant now) {
        return jdbcClient
                .sql("""
                        SELECT id, recipient_keycloak_sub, kind, order_id, shop_name, product_name, other_products,
                               amount, attempts, created_at
                        FROM waiting_emails WHERE next_attempt_at <= :now
                        ORDER BY next_attempt_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .query((rs, rowNum) -> new OrderEmail(
                        rs.getObject("id", UUID.class),
                        rs.getString("recipient_keycloak_sub"),
                        OrderEmail.Kind.valueOf(rs.getString("kind")),
                        rs.getObject("order_id", UUID.class),
                        rs.getString("shop_name"),
                        rs.getString("product_name"),
                        rs.getInt("other_products"),
                        rs.getBigDecimal("amount"),
                        rs.getInt("attempts"),
                        JdbcTimestamps.instant(rs, "created_at")))
                .optional();
    }

    @Override
    public void remove(UUID id) {
        jdbcClient
                .sql("DELETE FROM waiting_emails WHERE id = :id")
                .param("id", id)
                .update();
    }

    @Override
    public void retryAt(UUID id, Instant nextAttempt) {
        jdbcClient
                .sql("UPDATE waiting_emails SET attempts = attempts + 1, next_attempt_at = :next WHERE id = :id")
                .param("next", JdbcTimestamps.toUtc(nextAttempt))
                .param("id", id)
                .update();
    }
}
