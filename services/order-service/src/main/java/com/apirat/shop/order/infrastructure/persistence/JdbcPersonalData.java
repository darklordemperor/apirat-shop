package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.support.port.PersonalData;
import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orders stay, because sellers and the bookkeeping need them, but without saying who bought and where it was sent. An
 * order that is not finished keeps its address until then; an account cannot be deleted while there is one.
 */
@Repository
public class JdbcPersonalData implements PersonalData {

    /** An order o that still has to be delivered, or for which money has to go back. */
    static final String OPEN = """
            (o.status NOT IN ('COMPLETED', 'RETURNED', 'CANCELLED')
             OR coalesce(o.refund_status, 'SUCCEEDED') <> 'SUCCEEDED')""";

    private static final String EXPORT = """
            SELECT json_build_object(
                'orders', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT o.id, o.shop_name, o.status, o.subtotal, o.shipping_fee, o.product_discount,
                           o.shipping_discount, o.points_discount, o.total, o.refund_status,
                           o.cash_on_delivery, o.created_at, c.recipient_name, c.recipient_phone,
                           c.shipping_address, o.carrier, o.tracking_number, r.reason AS return_reason,
                           r.refund_amount AS return_refund, r.carrier AS return_carrier,
                           r.tracking_number AS return_tracking_number, c.gift_message,
                           (SELECT json_agg(x) FROM (
                               SELECT reason, status, replacement_option_label, carrier, tracking_number, requested_at
                               FROM order_exchanges WHERE order_id = o.id ORDER BY requested_at
                           ) x) AS exchanges,
                           (SELECT json_agg(i) FROM (
                               SELECT product_name, option_label, unit_price, quantity, discount
                               FROM order_items WHERE order_id = o.id ORDER BY position
                           ) i) AS items
                    FROM orders o JOIN checkouts c ON c.id = o.checkout_id LEFT JOIN order_returns r ON r.order_id = o.id
                    WHERE o.customer_keycloak_sub = :sub ORDER BY o.created_at
                ) t),
                'taxInvoices', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT i.order_id, i.number, i.buyer_name, i.buyer_tax_id, i.buyer_address, i.total, i.issued_at
                    FROM tax_invoices i JOIN orders o ON o.id = i.order_id
                    WHERE o.customer_keycloak_sub = :sub ORDER BY i.issued_at
                ) t),
                'points', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT order_id, kind, points, remaining, created_at, expires_at FROM point_lots
                    WHERE customer_keycloak_sub = :sub ORDER BY created_at
                ) t),
                'cart', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT variant_id, quantity, added_at FROM cart_items
                    WHERE customer_keycloak_sub = :sub ORDER BY added_at
                ) t),
                'savedForLater', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT variant_id, quantity, added_at FROM saved_items
                    WHERE customer_keycloak_sub = :sub ORDER BY added_at
                ) t),
                'collectedCoupons', (SELECT coalesce(json_agg(t), '[]') FROM (
                    SELECT c.code, x.collected_at FROM collected_coupons x JOIN coupons c ON c.id = x.coupon_id
                    WHERE x.customer_keycloak_sub = :sub ORDER BY x.collected_at
                ) t)
            )::text
            """;

    private static final List<String> ERASE =
            List.of("""
            DELETE FROM cart_items WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM saved_items WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM collected_coupons WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM member_coupon_quotas WHERE customer_keycloak_sub = :sub
            """, """
            DELETE FROM point_lots WHERE customer_keycloak_sub = :sub
            """, """
            UPDATE tax_invoices i SET buyer_name = '', buyer_tax_id = '', buyer_address = '' FROM orders o
            WHERE o.id = i.order_id AND o.customer_keycloak_sub = :sub
            """, """
            UPDATE order_returns r SET reason = '' FROM orders o
            WHERE o.id = r.order_id AND o.customer_keycloak_sub = :sub AND NOT """ + OPEN, """
            UPDATE order_exchanges x SET reason = '' FROM orders o
            WHERE o.id = x.order_id AND o.customer_keycloak_sub = :sub AND NOT """ + OPEN, """
            UPDATE checkouts c SET recipient_name = '', recipient_phone = '', shipping_address = '', gift_message = NULL
            WHERE c.customer_keycloak_sub = :sub AND NOT EXISTS (
                SELECT 1 FROM orders o WHERE o.checkout_id = c.id AND """ + OPEN + ")");

    private final JdbcClient jdbcClient;

    public JdbcPersonalData(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public String export(String keycloakSub) {
        return jdbcClient
                .sql(EXPORT)
                .param("sub", keycloakSub)
                .query(String.class)
                .single();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void erase(String keycloakSub) {
        ERASE.forEach(
                statement -> jdbcClient.sql(statement).param("sub", keycloakSub).update());
    }
}
