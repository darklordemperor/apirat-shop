package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ShopFrontRepository;
import com.apirat.shop.catalog.domain.model.ShopFront;
import com.apirat.shop.catalog.domain.model.ShopFront.Group;
import com.apirat.shop.catalog.domain.model.StoredPicture;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcShopFrontRepository implements ShopFrontRepository {

    private final JdbcClient jdbcClient;
    private final UnusedPictures files;

    public JdbcShopFrontRepository(JdbcClient jdbcClient, UnusedPictures files) {
        this.jdbcClient = jdbcClient;
        this.files = files;
    }

    @Override
    public ShopFront find(UUID shopId) {
        UUID cover = jdbcClient
                .sql("SELECT picture_id FROM shop_covers WHERE shop_id = :shopId")
                .param("shopId", shopId)
                .query(UUID.class)
                .optional()
                .orElse(null);
        List<UUID> featured =
                jdbcClient.sql("""
                        SELECT f.product_id FROM shop_featured_products f JOIN products p ON p.id = f.product_id
                        WHERE f.shop_id = :shopId AND p.deleted_at IS NULL ORDER BY f.position
                        """).param("shopId", shopId).query(UUID.class).list();
        List<Group> groups = jdbcClient
                .sql("""
                        SELECT g.id, g.name, ARRAY(
                                   SELECT i.product_id FROM shop_group_products i JOIN products p ON p.id = i.product_id
                                   WHERE i.group_id = g.id AND p.deleted_at IS NULL ORDER BY i.position) AS product_ids
                        FROM shop_groups g WHERE g.shop_id = :shopId ORDER BY g.position
                        """)
                .param("shopId", shopId)
                .query((rs, rowNum) -> new Group(rs.getObject("id", UUID.class), rs.getString("name"), List.of((UUID[])
                        rs.getArray("product_ids").getArray())))
                .list();
        return new ShopFront(cover, featured, groups);
    }

    @Override
    public List<VisibleGroup> findVisibleGroups(UUID shopId) {
        return jdbcClient
                .sql("""
                        SELECT g.id, g.name, count(*) AS products
                        FROM shop_groups g
                        JOIN shop_group_products i ON i.group_id = g.id
                        JOIN products p ON p.id = i.product_id
                        WHERE g.shop_id = :shopId AND p.deleted_at IS NULL AND NOT p.blocked AND NOT p.hidden
                        GROUP BY g.id, g.name, g.position
                        ORDER BY g.position
                        """)
                .param("shopId", shopId)
                .query(VisibleGroup.class)
                .list();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void setCover(UUID shopId, StoredPicture cover, Instant now) {
        lock(shopId);
        files.release(
                jdbcClient
                        .sql("DELETE FROM shop_covers WHERE shop_id = :shopId RETURNING picture_id")
                        .param("shopId", shopId)
                        .query(UUID.class)
                        .list(),
                now);
        if (cover != null) {
            files.use(cover.id());
            jdbcClient
                    .sql("""
                            INSERT INTO shop_covers (shop_id, picture_id, content_type, has_small)
                            VALUES (:shopId, :id, :contentType, :hasSmall)
                            """)
                    .param("shopId", shopId)
                    .param("id", cover.id())
                    .param("contentType", cover.contentType())
                    .param("hasSmall", cover.hasSmall())
                    .update();
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void setFeatured(UUID shopId, List<UUID> productIds) {
        lock(shopId);
        jdbcClient
                .sql("DELETE FROM shop_featured_products WHERE shop_id = :shopId")
                .param("shopId", shopId)
                .update();
        jdbcClient
                .sql("""
                        INSERT INTO shop_featured_products (shop_id, product_id, position)
                        SELECT :shopId, id, place FROM unnest(:ids) WITH ORDINALITY AS item (id, place)
                        """)
                .param("shopId", shopId)
                .param("ids", productIds.toArray(UUID[]::new))
                .update();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void setGroups(UUID shopId, List<Group> groups) {
        lock(shopId);
        List<UUID> known = jdbcClient
                .sql("DELETE FROM shop_groups WHERE shop_id = :shopId RETURNING id")
                .param("shopId", shopId)
                .query(UUID.class)
                .list();
        for (int position = 0; position < groups.size(); position++) {
            Group group = groups.get(position);
            // Links to a group go on working. An unknown id could be that of another shop
            UUID id = known.contains(group.id()) ? group.id() : UUID.randomUUID();
            jdbcClient
                    .sql(
                            "INSERT INTO shop_groups (id, shop_id, name, position) VALUES (:id, :shopId, :name, :position)")
                    .param("id", id)
                    .param("shopId", shopId)
                    .param("name", group.name())
                    .param("position", position)
                    .update();
            jdbcClient
                    .sql("""
                            INSERT INTO shop_group_products (group_id, product_id, position)
                            SELECT :groupId, id, place FROM unnest(:ids) WITH ORDINALITY AS item (id, place)
                            ON CONFLICT DO NOTHING
                            """)
                    .param("groupId", id)
                    .param("ids", group.productIds().toArray(UUID[]::new))
                    .update();
        }
    }

    @Override
    public List<UUID> findOwned(UUID shopId, List<UUID> productIds) {
        return findNames(shopId, productIds).stream().map(NamedProduct::id).toList();
    }

    @Override
    public List<NamedProduct> findNames(UUID shopId, List<UUID> productIds) {
        return jdbcClient
                .sql("""
                        SELECT id, name, image_url FROM products
                        WHERE shop_id = :shopId AND id = ANY (:ids) AND deleted_at IS NULL
                        """)
                .param("shopId", shopId)
                .param("ids", productIds.toArray(UUID[]::new))
                .query(NamedProduct.class)
                .list();
    }

    @Override
    public List<String> findQuickReplies(UUID shopId) {
        return jdbcClient
                .sql("SELECT quick_replies FROM shops WHERE id = :shopId")
                .param("shopId", shopId)
                .query((rs, rowNum) ->
                        List.of((String[]) rs.getArray("quick_replies").getArray()))
                .single();
    }

    @Override
    public void setQuickReplies(UUID shopId, List<String> texts) {
        jdbcClient
                .sql("UPDATE shops SET quick_replies = :texts WHERE id = :shopId")
                .param("texts", texts.toArray(String[]::new))
                .param("shopId", shopId)
                .update();
    }

    /** So that two changes of the same shop run one after the other. */
    private void lock(UUID shopId) {
        jdbcClient
                .sql("SELECT 1 FROM shops WHERE id = :shopId FOR NO KEY UPDATE")
                .param("shopId", shopId)
                .query(Integer.class)
                .single();
    }
}
