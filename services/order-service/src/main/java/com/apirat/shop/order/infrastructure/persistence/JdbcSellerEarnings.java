package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.SellerEarnings;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcSellerEarnings implements SellerEarnings {

    /**
     * For a query on orders o: {@code c.by_shop} tells whether the shop bears the discounts of the order,
     * {@code c.returned} is the price of what was returned, and {@code c.returned_discount} the discount on that,
     * without the points of the customer, which the platform bears.
     */
    static final String DISCOUNTS_AND_RETURNS = """
            CROSS JOIN LATERAL (
                SELECT EXISTS (
                    SELECT 1 FROM checkout_coupons used JOIN coupons ON coupons.id = used.coupon_id
                    WHERE used.checkout_id = o.checkout_id AND coupons.issuer = 'SHOP'
                ) AS by_shop, coalesce(max(r.items_amount), 0) AS returned,
                coalesce(max(r.items_amount - r.refund_amount - r.points_back), 0) AS returned_discount
                FROM order_returns r
                -- A return counts from the moment it is accepted
                WHERE r.order_id = o.id AND o.refund_status IS NOT NULL
            ) c
            """;

    /**
     * Needs {@link #DISCOUNTS_AND_RETURNS}: what the shop sold the products for. Not for orders that were returned as a
     * whole, whose refund includes the delivery.
     */
    static final String PRODUCTS_SOLD = """
            (o.subtotal - c.returned - CASE WHEN c.by_shop THEN o.product_discount - c.returned_discount ELSE 0 END)""";

    /**
     * The commission is a share of the price of the products, not of shipping. The shop bears the discount of its own
     * coupons; the platform bears that of the platform coupons. One checkout never has coupons of both.
     */
    private static final String EARNINGS = """
            SELECT coalesce(sum(products + shipping - commission), 0) AS seller_amount,
                   coalesce(sum(commission), 0) AS commission
            FROM (
                SELECT products, shipping, round(products * :rate, 2) AS commission
                FROM (
                    SELECT """ + PRODUCTS_SOLD + """
                           AS products,
                           o.shipping_fee - CASE WHEN c.by_shop THEN o.shipping_discount ELSE 0 END AS shipping
                    FROM orders o
                    """ + DISCOUNTS_AND_RETURNS + """
                    WHERE %s
                ) amounts
            ) with_commission
            """;

    private final JdbcClient jdbcClient;

    public JdbcSellerEarnings(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Earnings ofOrder(UUID orderId, BigDecimal commissionRate) {
        return jdbcClient
                .sql(EARNINGS.formatted("o.id = :id"))
                .param("id", orderId)
                .param("rate", commissionRate)
                .query(Earnings.class)
                .single();
    }

    @Override
    public Earnings pendingOf(String sellerKeycloakSub, BigDecimal commissionRate) {
        return jdbcClient
                .sql(EARNINGS.formatted("""
                        o.seller_keycloak_sub = :sub
                          AND o.status IN ('PAID', 'SHIPPED', 'EXCHANGE_REQUESTED', 'EXCHANGE_ACCEPTED',
                                           'RETURN_REQUESTED', 'RETURN_DISPUTED')
                        """))
                .param("sub", sellerKeycloakSub)
                .param("rate", commissionRate)
                .query(Earnings.class)
                .single();
    }
}
