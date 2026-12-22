package com.apirat.shop.inventory.infrastructure.persistence;

import com.apirat.shop.inventory.application.port.StockRepository;
import com.apirat.shop.inventory.domain.model.StockItem;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcStockRepository implements StockRepository {

    private static final String SELECT = "SELECT variant_id, product_id, on_hand, reserved FROM stock_items ";

    private final JdbcClient jdbcClient;

    public JdbcStockRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public void open(UUID variantId, UUID productId, UUID shopId, String sellerKeycloakSub, Instant createdAt) {
        jdbcClient.sql("""
                        INSERT INTO stock_items
                            (variant_id, product_id, shop_id, seller_keycloak_sub, created_at, updated_at)
                        VALUES (:variantId, :productId, :shopId, :sub, :createdAt, :createdAt)
                        ON CONFLICT (variant_id) DO NOTHING
                        """)
                .param("variantId", variantId)
                .param("productId", productId)
                .param("shopId", shopId)
                .param("sub", sellerKeycloakSub)
                .param("createdAt", JdbcTimestamps.toUtc(createdAt))
                .update();
    }

    @Override
    public List<StockItem> findByIds(Collection<UUID> variantIds) {
        return variantIds.isEmpty() ? List.of() : jdbcClient.sql(SELECT + "WHERE variant_id IN (:ids)")
                .param("ids", variantIds)
                .query(this::mapRow)
                .list();
    }

    @Override
    public List<UUID> findProductsInStock(Collection<UUID> productIds) {
        return productIds.isEmpty() ? List.of() : jdbcClient.sql("""
                        SELECT DISTINCT product_id FROM stock_items
                        WHERE product_id IN (:ids) AND on_hand > reserved
                        """)
                .param("ids", productIds)
                .query(UUID.class)
                .list();
    }

    @Override
    public List<StockItem> findOwnedByProduct(String sellerKeycloakSub, UUID productId) {
        return jdbcClient.sql(SELECT + "WHERE seller_keycloak_sub = :sub AND product_id = :productId")
                .param("sub", sellerKeycloakSub)
                .param("productId", productId)
                .query(this::mapRow)
                .list();
    }

    @Override
    public Optional<StockItem> lockOwned(String sellerKeycloakSub, UUID variantId) {
        return jdbcClient.sql(SELECT + "WHERE seller_keycloak_sub = :sub AND variant_id = :id FOR UPDATE")
                .param("sub", sellerKeycloakSub)
                .param("id", variantId)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public void setOnHand(UUID variantId, int onHand, Instant updatedAt) {
        jdbcClient.sql("UPDATE stock_items SET on_hand = :onHand, updated_at = :now WHERE variant_id = :id")
                .param("onHand", onHand)
                .param("now", JdbcTimestamps.toUtc(updatedAt))
                .param("id", variantId)
                .update();
    }

    @Override
    public List<StockItem> lockAll(Collection<UUID> variantIds) {
        return jdbcClient.sql(SELECT + "WHERE variant_id IN (:ids) ORDER BY variant_id FOR UPDATE")
                .param("ids", variantIds)
                .query(this::mapRow)
                .list();
    }

    @Override
    public void adjust(Map<UUID, Integer> quantities, int onHandSign, int reservedSign, Instant updatedAt) {
        quantities.forEach((variantId, quantity) -> jdbcClient.sql("""
                        UPDATE stock_items
                        SET on_hand = on_hand + :onHand, reserved = reserved + :reserved, updated_at = :now
                        WHERE variant_id = :id
                        """)
                .param("onHand", onHandSign * quantity)
                .param("reserved", reservedSign * quantity)
                .param("now", JdbcTimestamps.toUtc(updatedAt))
                .param("id", variantId)
                .update());
    }

    private StockItem mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new StockItem(
                rs.getObject("variant_id", UUID.class),
                rs.getObject("product_id", UUID.class),
                rs.getInt("on_hand"),
                rs.getInt("reserved"));
    }
}
