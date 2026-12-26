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
import java.util.stream.Collectors;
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
        jdbcClient
                .sql("""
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
        return variantIds.isEmpty()
                ? List.of()
                : jdbcClient
                        .sql(SELECT + "WHERE variant_id IN (:ids)")
                        .param("ids", variantIds)
                        .query(this::mapRow)
                        .list();
    }

    @Override
    public List<UUID> findProductsInStock(Collection<UUID> productIds) {
        return productIds.isEmpty()
                ? List.of()
                : jdbcClient.sql("""
                        SELECT DISTINCT product_id FROM stock_items
                        WHERE product_id IN (:ids) AND on_hand > reserved
                        """).param("ids", productIds).query(UUID.class).list();
    }

    @Override
    public List<StockItem> findOwnedByProducts(String sellerKeycloakSub, Collection<UUID> productIds) {
        return jdbcClient
                .sql(SELECT + "WHERE seller_keycloak_sub = :sub AND product_id IN (:productIds)")
                .param("sub", sellerKeycloakSub)
                .param("productIds", productIds)
                .query(this::mapRow)
                .list();
    }

    @Override
    public List<StockItem> findLow(String sellerKeycloakSub, int maxAvailable, int limit) {
        return jdbcClient
                .sql(SELECT + """
                        WHERE seller_keycloak_sub = :sub AND on_hand - reserved <= :maxAvailable
                        ORDER BY updated_at DESC, variant_id
                        LIMIT :limit
                        """)
                .param("sub", sellerKeycloakSub)
                .param("maxAvailable", maxAvailable)
                .param("limit", limit)
                .query(this::mapRow)
                .list();
    }

    @Override
    public Optional<StockItem> lockOwned(String sellerKeycloakSub, UUID variantId) {
        return jdbcClient
                .sql(SELECT + "WHERE seller_keycloak_sub = :sub AND variant_id = :id FOR UPDATE")
                .param("sub", sellerKeycloakSub)
                .param("id", variantId)
                .query(this::mapRow)
                .optional();
    }

    @Override
    public void setOnHand(UUID variantId, int onHand, Instant updatedAt) {
        jdbcClient
                .sql("UPDATE stock_items SET on_hand = :onHand, updated_at = :now WHERE variant_id = :id")
                .param("onHand", onHand)
                .param("now", JdbcTimestamps.toUtc(updatedAt))
                .param("id", variantId)
                .update();
    }

    @Override
    public List<StockItem> lockAll(Collection<UUID> variantIds) {
        return jdbcClient
                .sql(SELECT + "WHERE variant_id IN (:ids) ORDER BY variant_id FOR UPDATE")
                .param("ids", variantIds)
                .query(this::mapRow)
                .list();
    }

    @Override
    public void adjust(Map<UUID, Integer> quantities, int onHandSign, int reservedSign, Instant updatedAt) {
        quantities.forEach((variantId, quantity) -> jdbcClient
                .sql("""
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

    @Override
    public Optional<List<UUID>> refreshProductState(UUID productId) {
        // Locked in its own statement: the next one then also sees what the transaction before us committed
        jdbcClient
                .sql(
                        "INSERT INTO product_stock_states (product_id, in_stock) VALUES (:id, FALSE) ON CONFLICT DO NOTHING")
                .param("id", productId)
                .update();
        jdbcClient
                .sql("SELECT 1 FROM product_stock_states WHERE product_id = :id FOR UPDATE")
                .param("id", productId)
                .query(Integer.class)
                .single();
        return jdbcClient
                .sql("""
                        UPDATE product_stock_states
                           SET available_variants = now.variants, in_stock = now.variants <> '{}'
                          FROM (SELECT ARRAY(SELECT variant_id FROM stock_items
                                             WHERE product_id = :id AND on_hand > reserved
                                             ORDER BY variant_id) AS variants) now
                         WHERE product_id = :id
                           AND (available_variants <> now.variants OR in_stock <> (now.variants <> '{}'))
                        RETURNING available_variants
                        """)
                .param("id", productId)
                .query((rs, rowNum) ->
                        List.of((UUID[]) rs.getArray("available_variants").getArray()))
                .optional();
    }

    @Override
    public Map<UUID, Integer> sumAvailable(String sellerKeycloakSub, Collection<UUID> productIds) {
        return jdbcClient
                .sql("""
                        SELECT product_id, sum(on_hand - reserved) AS available FROM stock_items
                        WHERE seller_keycloak_sub = :sub AND product_id IN (:ids)
                        GROUP BY product_id
                        """)
                .param("sub", sellerKeycloakSub)
                .param("ids", productIds)
                .query((rs, rowNum) -> Map.entry(rs.getObject("product_id", UUID.class), rs.getInt("available")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    private StockItem mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new StockItem(
                rs.getObject("variant_id", UUID.class),
                rs.getObject("product_id", UUID.class),
                rs.getInt("on_hand"),
                rs.getInt("reserved"));
    }
}
