package com.apirat.shop.user.infrastructure.persistence;

import com.apirat.shop.support.port.PersonalData;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What was paid for a membership stays, without a name. The row in {@code users} stays too, so that a login that is still
 * valid for some minutes cannot create the account again.
 */
@Repository
public class JdbcPersonalData implements PersonalData {

    private static final String EXPORT = """
            SELECT json_build_object(
                'profile', (SELECT row_to_json(t) FROM (
                    SELECT username, email, display_name, order_emails, language, created_at FROM users WHERE keycloak_sub = :sub
                ) t),
                'addresses', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT a.recipient_name, a.phone, a.address, a.postal_code, a.is_default, a.created_at
                    FROM delivery_addresses a JOIN users u ON u.id = a.user_id
                    WHERE u.keycloak_sub = :sub ORDER BY a.created_at
                ) t),
                'memberships', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT p.kind, p.tier, p.period, p.amount, p.status, p.created_at
                    FROM subscription_purchases p JOIN users u ON u.id = p.user_id
                    WHERE u.keycloak_sub = :sub ORDER BY p.created_at
                ) t),
                'membershipRenewal', (SELECT row_to_json(t) FROM (
                    SELECT r.created_at, r.tier, r.period, r.price, r.next_attempt_at
                    FROM subscription_renewals r JOIN users u ON u.id = r.user_id WHERE u.keycloak_sub = :sub
                ) t),
                'sellerApplications', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT a.shop_name, a.description, a.phone, a.pickup_address, a.status, a.rejection_reason, a.created_at
                    FROM seller_applications a JOIN users u ON u.id = a.user_id
                    WHERE u.keycloak_sub = :sub ORDER BY a.created_at
                ) t),
                'shopStaff', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT owner.display_name AS owner_name, s.permissions, s.invited_at, s.accepted_at
                    FROM shop_staff s JOIN users owner ON owner.keycloak_sub = s.owner_keycloak_sub
                    WHERE s.staff_keycloak_sub = :sub ORDER BY s.invited_at
                ) t),
                'pushSubscriptions', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT endpoint, language, created_at
                    FROM push_subscriptions WHERE keycloak_sub = :sub ORDER BY created_at
                ) t),
                'notifications', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT kind, order_id, shop_name, product_name, created_at, read_at
                    FROM notifications WHERE recipient_keycloak_sub = :sub ORDER BY created_at
                ) t)
            )::text
            """;

    private static final List<String> ERASE = List.of(
            """
            DELETE FROM subscription_renewals WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
            """,
            """
            DELETE FROM delivery_addresses WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
            """,
            """
            DELETE FROM seller_applications WHERE user_id = (SELECT id FROM users WHERE keycloak_sub = :sub)
            """,
            """
            DELETE FROM shop_staff WHERE staff_keycloak_sub = :sub
            """,
            """
            DELETE FROM notifications WHERE recipient_keycloak_sub = :sub
            """,
            """
            DELETE FROM push_subscriptions WHERE keycloak_sub = :sub
            """,
            """
            DELETE FROM waiting_emails WHERE recipient_keycloak_sub = :sub
            """,
            """
            UPDATE users SET username = 'deleted-' || id, email = '', display_name = '', deleted_at = now()
            WHERE keycloak_sub = :sub AND deleted_at IS NULL
            """);

    private final JdbcClient jdbcClient;

    public JdbcPersonalData(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public String export(String keycloakSub) {
        return jdbcClient.sql(EXPORT).param("sub", keycloakSub).query(String.class).single();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void erase(String keycloakSub) {
        ERASE.forEach(statement -> jdbcClient.sql(statement).param("sub", keycloakSub).update());
    }
}
