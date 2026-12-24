package com.apirat.shop.order.infrastructure.persistence;

import com.apirat.shop.order.application.port.CartRepository;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCartRepository implements CartRepository {

    private final JdbcClient jdbcClient;

    public JdbcCartRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<CartLine> findLines(String customerKeycloakSub) {
        return jdbcClient.sql("""
                        SELECT variant_id, quantity FROM cart_items
                        WHERE customer_keycloak_sub = :sub
                        ORDER BY added_at, variant_id
                        """)
                .param("sub", customerKeycloakSub)
                .query((rs, rowNum) -> new CartLine(rs.getObject("variant_id", UUID.class), rs.getInt("quantity")))
                .list();
    }

    @Override
    public void add(String customerKeycloakSub, CartLine line, Instant addedAt) {
        insert(customerKeycloakSub, line, addedAt,
                "DO UPDATE SET quantity = LEAST(cart_items.quantity + excluded.quantity, " + CartLine.MAX_QUANTITY + ")");
    }

    @Override
    public void countAddition(UUID productId, String sellerKeycloakSub, LocalDate day) {
        jdbcClient.sql("""
                        INSERT INTO cart_additions (product_id, day, seller_keycloak_sub, times)
                        VALUES (:productId, :day, :sub, 1)
                        ON CONFLICT (product_id, day) DO UPDATE SET times = cart_additions.times + 1
                        """)
                .param("productId", productId)
                .param("day", day)
                .param("sub", sellerKeycloakSub)
                .update();
    }

    @Override
    public boolean setQuantity(String customerKeycloakSub, CartLine line) {
        return jdbcClient.sql("""
                        UPDATE cart_items SET quantity = :quantity
                        WHERE customer_keycloak_sub = :sub AND variant_id = :variantId
                        """)
                .param("quantity", line.quantity())
                .param("sub", customerKeycloakSub)
                .param("variantId", line.variantId())
                .update() == 1;
    }

    @Override
    public void remove(String customerKeycloakSub, Collection<UUID> variantIds) {
        jdbcClient.sql("DELETE FROM cart_items WHERE customer_keycloak_sub = :sub AND variant_id IN (:ids)")
                .param("sub", customerKeycloakSub)
                .param("ids", variantIds)
                .update();
    }

    @Override
    public void restore(String customerKeycloakSub, List<CartLine> lines, Instant restoredAt) {
        lines.forEach(line -> insert(customerKeycloakSub, line, restoredAt, "DO NOTHING"));
    }

    /** {@code onConflict} is always one of the two constants above, never user input. */
    private void insert(String customerKeycloakSub, CartLine line, Instant addedAt, String onConflict) {
        jdbcClient.sql("""
                        INSERT INTO cart_items (customer_keycloak_sub, variant_id, quantity, added_at)
                        VALUES (:sub, :variantId, :quantity, :addedAt)
                        ON CONFLICT (customer_keycloak_sub, variant_id)
                        """ + onConflict)
                .param("sub", customerKeycloakSub)
                .param("variantId", line.variantId())
                .param("quantity", line.quantity())
                .param("addedAt", JdbcTimestamps.toUtc(addedAt))
                .update();
    }
}
