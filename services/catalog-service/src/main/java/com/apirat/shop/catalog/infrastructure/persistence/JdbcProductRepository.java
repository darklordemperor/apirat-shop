package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.model.OptionGroup;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.catalog.domain.model.ProductVariant;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class JdbcProductRepository implements ProductRepository {

    private static final String SELECT_PRODUCT = """
            SELECT id, shop_id, category_id, slug, name, description, image_url, blocked, version, created_at, updated_at
            FROM products
            WHERE deleted_at IS NULL AND
            """;

    private final JdbcClient jdbcClient;

    public JdbcProductRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public Optional<Product> findById(UUID id) {
        return jdbcClient.sql(SELECT_PRODUCT + " id = :id")
                .param("id", id)
                .query(ProductRow::from)
                .optional()
                .map(this::loadAggregate);
    }

    @Override
    public Optional<Product> findBySlug(String slug) {
        return jdbcClient.sql(SELECT_PRODUCT + " slug = :slug")
                .param("slug", slug)
                .query(ProductRow::from)
                .optional()
                .map(this::loadAggregate);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insert(Product product) {
        jdbcClient.sql("""
                        INSERT INTO products
                            (id, shop_id, category_id, slug, name, description, min_price, version, created_at, updated_at)
                        VALUES
                            (:id, :shopId, :categoryId, :slug, :name, :description, :minPrice, :version, :createdAt,
                             :updatedAt)
                        """)
                .param("id", product.id())
                .param("shopId", product.shopId())
                .param("categoryId", product.categoryId())
                .param("slug", product.slug())
                .param("name", product.name())
                .param("description", product.description())
                .param("minPrice", product.lowestPrice())
                .param("version", product.version())
                .param("createdAt", JdbcTimestamps.toUtc(product.createdAt()))
                .param("updatedAt", JdbcTimestamps.toUtc(product.updatedAt()))
                .update();
        insertOptionGroups(product);
        saveVariants(product);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean update(Product revised) {
        int updated = jdbcClient.sql("""
                        UPDATE products
                           SET category_id = :categoryId, name = :name, description = :description,
                               min_price = :minPrice, version = :version, updated_at = :updatedAt
                         WHERE id = :id AND version = :version - 1 AND deleted_at IS NULL
                        """)
                .param("categoryId", revised.categoryId())
                .param("name", revised.name())
                .param("description", revised.description())
                .param("minPrice", revised.lowestPrice())
                .param("version", revised.version())
                .param("updatedAt", JdbcTimestamps.toUtc(revised.updatedAt()))
                .param("id", revised.id())
                .update();
        if (updated == 0) {
            return false;
        }

        jdbcClient.sql("DELETE FROM product_option_groups WHERE product_id = :id").param("id", revised.id()).update();
        insertOptionGroups(revised);
        jdbcClient.sql("""
                        DELETE FROM product_option_pictures
                        WHERE product_id = :id AND option_value <> ALL (CAST(:values AS TEXT[]))
                        """)
                .param("id", revised.id())
                .param("values", revised.picturedValues().toArray(String[]::new))
                .update();
        // Retire all first, then re-activate the kept ones: this lets two variants swap SKUs without
        // tripping the partial unique indexes halfway through
        jdbcClient.sql("UPDATE product_variants SET active = FALSE WHERE product_id = :id AND active")
                .param("id", revised.id())
                .update();
        saveVariants(revised);
        return true;
    }

    @Override
    public boolean setBlocked(UUID id, boolean blocked, Instant updatedAt) {
        return jdbcClient.sql("""
                        UPDATE products
                           SET blocked = :blocked, updated_at = :updatedAt
                         WHERE id = :id AND deleted_at IS NULL
                        """)
                .param("blocked", blocked)
                .param("updatedAt", JdbcTimestamps.toUtc(updatedAt))
                .param("id", id)
                .update() == 1;
    }

    @Override
    public void setInStock(UUID id, boolean inStock, Instant changedAt) {
        jdbcClient.sql("""
                        UPDATE products SET in_stock = :inStock, stock_changed_at = :changedAt
                         WHERE id = :id AND (stock_changed_at IS NULL OR stock_changed_at < :changedAt)
                        """)
                .param("inStock", inStock)
                .param("changedAt", JdbcTimestamps.toUtc(changedAt))
                .param("id", id)
                .update();
    }

    @Override
    public boolean softDelete(UUID id, Instant deletedAt) {
        // One statement: hiding the product and freeing its SKUs for reuse happen together
        return jdbcClient.sql("""
                        WITH deleted AS (
                            UPDATE products
                               SET deleted_at = :deletedAt, updated_at = :deletedAt
                             WHERE id = :id AND deleted_at IS NULL
                            RETURNING id
                        ), retired AS (
                            UPDATE product_variants v SET active = FALSE
                              FROM deleted d
                             WHERE v.product_id = d.id AND v.active
                        )
                        SELECT count(*) FROM deleted
                        """)
                .param("deletedAt", JdbcTimestamps.toUtc(deletedAt))
                .param("id", id)
                .query(Long.class)
                .single() == 1;
    }

    private void insertOptionGroups(Product product) {
        for (int position = 0; position < product.optionGroups().size(); position++) {
            OptionGroup group = product.optionGroups().get(position);
            UUID groupId = UUID.randomUUID();
            jdbcClient.sql("""
                            INSERT INTO product_option_groups (id, product_id, name, position)
                            VALUES (:id, :productId, :name, :position)
                            """)
                    .param("id", groupId)
                    .param("productId", product.id())
                    .param("name", group.name())
                    .param("position", position)
                    .update();
            jdbcClient.sql("""
                            INSERT INTO product_option_values (id, group_id, value, position)
                            SELECT gen_random_uuid(), :groupId, item.value, item.ordinality - 1
                            FROM unnest(CAST(:values AS TEXT[])) WITH ORDINALITY AS item(value, ordinality)
                            """)
                    .param("groupId", groupId)
                    .param("values", group.values().toArray(String[]::new))
                    .update();
        }
    }

    private void saveVariants(Product product) {
        try {
            for (int position = 0; position < product.variants().size(); position++) {
                ProductVariant variant = product.variants().get(position);
                jdbcClient.sql("""
                                INSERT INTO product_variants
                                    (id, product_id, shop_id, sku, price, option_values, position, active, created_at)
                                VALUES
                                    (:id, :productId, :shopId, :sku, :price, CAST(:optionValues AS TEXT[]),
                                     :position, TRUE, :createdAt)
                                ON CONFLICT (id) DO UPDATE
                                    SET sku = EXCLUDED.sku, price = EXCLUDED.price,
                                        position = EXCLUDED.position, active = TRUE
                                """)
                        .param("id", variant.id())
                        .param("productId", product.id())
                        .param("shopId", product.shopId())
                        .param("sku", variant.sku())
                        .param("price", variant.price())
                        .param("optionValues", variant.optionValues().toArray(String[]::new))
                        .param("position", position)
                        .param("createdAt", JdbcTimestamps.toUtc(product.updatedAt()))
                        .update();
            }
        } catch (DuplicateKeyException ex) {
            // Option combinations are already unique in ProductDraft, so only the shop-wide SKU can collide
            throw new BusinessConflictException("sku-taken", "A SKU is already used by another product in your shop");
        }
    }

    private Product loadAggregate(ProductRow row) {
        List<OptionGroup> groups = jdbcClient.sql("""
                        SELECT g.name, array_agg(v.value ORDER BY v.position) AS option_values
                        FROM product_option_groups g
                        JOIN product_option_values v ON v.group_id = g.id
                        WHERE g.product_id = :productId
                        GROUP BY g.id, g.name, g.position
                        ORDER BY g.position
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> new OptionGroup(rs.getString("name"), textArray(rs, "option_values")))
                .list();
        List<ProductVariant> variants = jdbcClient.sql("""
                        SELECT id, sku, price, option_values
                        FROM product_variants
                        WHERE product_id = :productId AND active
                        ORDER BY position
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> new ProductVariant(
                        rs.getObject("id", UUID.class),
                        rs.getString("sku"),
                        rs.getBigDecimal("price"),
                        textArray(rs, "option_values")))
                .list();
        Map<String, String> optionImageUrls = jdbcClient.sql("""
                        SELECT option_value, image_url FROM product_option_pictures WHERE product_id = :productId
                        """)
                .param("productId", row.id())
                .query((rs, rowNum) -> Map.entry(rs.getString("option_value"), rs.getString("image_url")))
                .list()
                .stream()
                .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
        return new Product(
                row.id(), row.shopId(), row.categoryId(), row.slug(), row.name(), row.description(),
                row.imageUrl(), optionImageUrls, row.blocked(), row.version(), groups, variants, row.createdAt(),
                row.updatedAt());
    }

    private static List<String> textArray(ResultSet rs, String column) throws SQLException {
        return List.of((String[]) rs.getArray(column).getArray());
    }

    private record ProductRow(
            UUID id,
            UUID shopId,
            UUID categoryId,
            String slug,
            String name,
            String description,
            String imageUrl,
            boolean blocked,
            long version,
            Instant createdAt,
            Instant updatedAt
    ) {
        static ProductRow from(ResultSet rs, int rowNum) throws SQLException {
            return new ProductRow(
                    rs.getObject("id", UUID.class),
                    rs.getObject("shop_id", UUID.class),
                    rs.getObject("category_id", UUID.class),
                    rs.getString("slug"),
                    rs.getString("name"),
                    rs.getString("description"),
                    rs.getString("image_url"),
                    rs.getBoolean("blocked"),
                    rs.getLong("version"),
                    JdbcTimestamps.instant(rs, "created_at"),
                    JdbcTimestamps.instant(rs, "updated_at"));
        }
    }
}
