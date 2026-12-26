package com.apirat.shop.inventory.infrastructure.persistence;

import com.apirat.shop.inventory.application.port.StockHistory;
import com.apirat.shop.inventory.domain.model.MovementReason;
import com.apirat.shop.inventory.domain.model.StockMovement;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import com.apirat.shop.support.port.PersonalData;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The names in the history are all this service knows about people. */
@Repository
public class JdbcStockHistory implements StockHistory, PersonalData {

    private static final String OF_PRODUCT = """
             FROM stock_movements m JOIN stock_items s ON s.variant_id = m.variant_id
            WHERE s.seller_keycloak_sub = :sub AND s.product_id = :productId
            """;

    private final JdbcClient jdbcClient;

    public JdbcStockHistory(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void add(StockMovement movement, String actorSub) {
        jdbcClient
                .sql("""
                        INSERT INTO stock_movements
                            (variant_id, reason, change, on_hand_after, order_id, actor_keycloak_sub, actor_name, changed_at)
                        VALUES (:variantId, :reason, :change, :after, :orderId, :actorSub, :actorName, :changedAt)
                        """)
                .param("variantId", movement.variantId())
                .param("reason", movement.reason().name())
                .param("change", movement.change())
                .param("after", movement.onHandAfter())
                .param("orderId", movement.orderId())
                .param("actorSub", actorSub)
                .param("actorName", movement.actorName())
                .param("changedAt", JdbcTimestamps.toUtc(movement.changedAt()))
                .update();
    }

    @Override
    public MovementPage findByProduct(String sellerKeycloakSub, UUID productId, int page, int size) {
        long total = jdbcClient
                .sql("SELECT count(*)" + OF_PRODUCT)
                .param("sub", sellerKeycloakSub)
                .param("productId", productId)
                .query(Long.class)
                .single();
        return new MovementPage(
                jdbcClient
                        .sql("""
                                SELECT m.variant_id, m.reason, m.change, m.on_hand_after, m.order_id, m.actor_name,
                                       m.changed_at
                                """ + OF_PRODUCT + " ORDER BY m.id DESC LIMIT :limit OFFSET :offset")
                        .param("sub", sellerKeycloakSub)
                        .param("productId", productId)
                        .param("limit", size)
                        .param("offset", (long) page * size)
                        .query((rs, rowNum) -> new StockMovement(
                                rs.getObject("variant_id", UUID.class),
                                MovementReason.valueOf(rs.getString("reason")),
                                rs.getInt("change"),
                                rs.getInt("on_hand_after"),
                                rs.getObject("order_id", UUID.class),
                                rs.getString("actor_name"),
                                JdbcTimestamps.instant(rs, "changed_at")))
                        .list(),
                page,
                size,
                total);
    }

    @Override
    public String export(String keycloakSub) {
        return jdbcClient.sql("""
                        SELECT json_build_object('stockCounts', (SELECT coalesce(json_agg(t), '[]') FROM (
                            SELECT variant_id, actor_name AS name, change, on_hand_after, changed_at FROM stock_movements
                            WHERE actor_keycloak_sub = :sub ORDER BY id
                        ) t))::text
                        """).param("sub", keycloakSub).query(String.class).single();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void erase(String keycloakSub) {
        jdbcClient.sql("""
                        UPDATE stock_movements SET actor_keycloak_sub = NULL, actor_name = NULL
                        WHERE actor_keycloak_sub = :sub
                        """).param("sub", keycloakSub).update();
    }
}
