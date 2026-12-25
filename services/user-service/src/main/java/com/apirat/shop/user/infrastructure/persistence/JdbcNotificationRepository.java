package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.contracts.events.NotificationCreatedEvent;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.support.port.EventOutbox;
import com.apirat.shop.user.application.port.NotificationRepository;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcNotificationRepository implements NotificationRepository {

    private final JdbcClient jdbcClient;
    private final EventOutbox outbox;
    private final Clock clock;

    public JdbcNotificationRepository(JdbcClient jdbcClient, EventOutbox outbox, Clock clock) {
        this.jdbcClient = jdbcClient;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(Notification notification) {
        jdbcClient
                .sql("""
                        INSERT INTO notifications
                            (id, recipient_keycloak_sub, kind, order_id, shop_name, product_name, other_products,
                             product_slug, price, created_at)
                        VALUES (:id, :recipient, :kind, :orderId, :shopName, :productName, :otherProducts,
                                :productSlug, :price, :createdAt)
                        """)
                .param("id", notification.id())
                .param("recipient", notification.recipientKeycloakSub())
                .param("kind", notification.kind().name())
                .param("orderId", notification.orderId())
                .param("shopName", notification.shopName())
                .param("productName", notification.productName())
                .param("otherProducts", notification.otherProducts())
                .param("productSlug", notification.productSlug())
                .param("price", notification.price(), Types.NUMERIC)
                .param("createdAt", JdbcTimestamps.toUtc(notification.createdAt()))
                .update();
        jdbcClient
                .sql("""
                        INSERT INTO waiting_pushes (notification_id, subscription_id, next_attempt_at)
                        SELECT :id, id, :now FROM push_subscriptions WHERE keycloak_sub = :recipient
                        """)
                .param("id", notification.id())
                .param("now", JdbcTimestamps.toUtc(Instant.now(clock)))
                .param("recipient", notification.recipientKeycloakSub())
                .update();
        outbox.append(
                NotificationCreatedEvent.TOPIC,
                "notification",
                notification.recipientKeycloakSub(),
                Instant.now(clock),
                new NotificationCreatedEvent(notification.recipientKeycloakSub()));
    }

    @Override
    public NotificationPage find(String recipientKeycloakSub, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*) FROM notifications WHERE recipient_keycloak_sub = :recipient")
                .param("recipient", recipientKeycloakSub)
                .query(Long.class)
                .single();
        return new NotificationPage(
                jdbcClient
                        .sql("""
                        SELECT id, recipient_keycloak_sub, kind, order_id, shop_name, product_name, other_products,
                               product_slug, price, created_at, read_at IS NOT NULL AS read
                        FROM notifications
                        WHERE recipient_keycloak_sub = :recipient
                        ORDER BY created_at DESC, id
                        LIMIT :limit OFFSET :offset
                        """)
                        .param("recipient", recipientKeycloakSub)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query(JdbcNotificationRepository::mapRow)
                        .list(),
                page,
                size,
                total);
    }

    @Override
    public long countUnread(String recipientKeycloakSub) {
        return jdbcClient
                .sql("""
                        SELECT count(*) FROM notifications
                        WHERE recipient_keycloak_sub = :recipient AND read_at IS NULL
                        """)
                .param("recipient", recipientKeycloakSub)
                .query(Long.class)
                .single();
    }

    @Override
    public void markRead(String recipientKeycloakSub, Instant createdUntil, Instant now) {
        jdbcClient
                .sql("""
                        UPDATE notifications SET read_at = :now
                        WHERE recipient_keycloak_sub = :recipient AND read_at IS NULL AND created_at <= :until
                        """)
                .param("recipient", recipientKeycloakSub)
                .param("until", JdbcTimestamps.toUtc(createdUntil))
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
    }

    @Override
    public int deleteCreatedBefore(Instant before) {
        return jdbcClient
                .sql("DELETE FROM notifications WHERE created_at < :before")
                .param("before", JdbcTimestamps.toUtc(before))
                .update();
    }

    static Notification mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new Notification(
                rs.getObject("id", UUID.class),
                rs.getString("recipient_keycloak_sub"),
                NotificationKind.valueOf(rs.getString("kind")),
                rs.getObject("order_id", UUID.class),
                rs.getString("shop_name"),
                rs.getString("product_name"),
                rs.getInt("other_products"),
                rs.getString("product_slug"),
                rs.getBigDecimal("price"),
                JdbcTimestamps.instant(rs, "created_at"),
                rs.getBoolean("read"));
    }
}
