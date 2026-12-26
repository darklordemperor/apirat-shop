package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.user.application.port.PushSubscriptionRepository;
import com.apirat.shop.user.domain.model.Language;
import com.apirat.shop.user.domain.model.PushSubscription;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcPushSubscriptionRepository implements PushSubscriptionRepository {

    private final JdbcClient jdbcClient;

    public JdbcPushSubscriptionRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<String> findEndpoints(String keycloakSub) {
        return jdbcClient
                .sql("SELECT endpoint FROM push_subscriptions WHERE keycloak_sub = :sub")
                .param("sub", keycloakSub)
                .query(String.class)
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void save(PushSubscription subscription, int keep, Instant now) {
        // Not an update: what still waits for the one who used the browser before must not reach the next one
        jdbcClient
                .sql("DELETE FROM push_subscriptions WHERE endpoint = :endpoint")
                .param("endpoint", subscription.endpoint())
                .update();
        jdbcClient
                .sql("""
                        INSERT INTO push_subscriptions
                            (id, keycloak_sub, endpoint, browser_key, auth_secret, language, created_at)
                        VALUES (:id, :sub, :endpoint, :browserKey, :authSecret, :language, :now)
                        ON CONFLICT (endpoint) DO NOTHING
                        """)
                .param("id", subscription.id())
                .param("sub", subscription.keycloakSub())
                .param("endpoint", subscription.endpoint())
                .param("browserKey", subscription.browserKey())
                .param("authSecret", subscription.authSecret())
                .param("language", subscription.language().name().toLowerCase(Locale.ROOT))
                .param("now", JdbcTimestamps.toUtc(now))
                .update();
        jdbcClient
                .sql("""
                        DELETE FROM push_subscriptions WHERE id IN (
                            SELECT id FROM push_subscriptions WHERE keycloak_sub = :sub
                            ORDER BY created_at DESC, id OFFSET :keep)
                        """)
                .param("sub", subscription.keycloakSub())
                .param("keep", keep)
                .update();
    }

    @Override
    public void delete(UUID id) {
        jdbcClient
                .sql("DELETE FROM push_subscriptions WHERE id = :id")
                .param("id", id)
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<WaitingPush> lockNextDue(Instant now) {
        return jdbcClient
                .sql("""
                        SELECT n.id, n.recipient_keycloak_sub, n.kind, n.order_id, n.shop_name, n.product_name,
                               n.other_products, n.product_slug, n.price, n.created_at, n.read_at IS NOT NULL AS read,
                               s.id AS subscription_id, s.keycloak_sub, s.endpoint, s.browser_key, s.auth_secret,
                               s.language, w.attempts
                        FROM waiting_pushes w
                        JOIN notifications n ON n.id = w.notification_id
                        JOIN push_subscriptions s ON s.id = w.subscription_id
                        WHERE w.next_attempt_at <= :now
                        ORDER BY w.next_attempt_at LIMIT 1 FOR UPDATE OF w SKIP LOCKED
                        """)
                .param("now", JdbcTimestamps.toUtc(now))
                .query((rs, rowNum) -> new WaitingPush(
                        JdbcNotificationRepository.mapRow(rs, rowNum),
                        new PushSubscription(
                                rs.getObject("subscription_id", UUID.class),
                                rs.getString("keycloak_sub"),
                                rs.getString("endpoint"),
                                rs.getString("browser_key"),
                                rs.getString("auth_secret"),
                                Language.valueOf(rs.getString("language").toUpperCase(Locale.ROOT))),
                        rs.getInt("attempts")))
                .optional();
    }

    @Override
    public void remove(WaitingPush push) {
        jdbcClient
                .sql("""
                        DELETE FROM waiting_pushes
                        WHERE notification_id = :notification AND subscription_id = :subscription
                        """)
                .param("notification", push.notification().id())
                .param("subscription", push.subscription().id())
                .update();
    }

    @Override
    public void retryAt(WaitingPush push, Instant nextAttempt) {
        jdbcClient
                .sql("""
                        UPDATE waiting_pushes SET attempts = attempts + 1, next_attempt_at = :next
                        WHERE notification_id = :notification AND subscription_id = :subscription
                        """)
                .param("next", JdbcTimestamps.toUtc(nextAttempt))
                .param("notification", push.notification().id())
                .param("subscription", push.subscription().id())
                .update();
    }
}
