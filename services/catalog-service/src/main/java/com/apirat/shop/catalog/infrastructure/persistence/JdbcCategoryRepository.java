package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.support.persistence.JdbcTimestamps;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcCategoryRepository implements CategoryRepository {

    /** Needs the category as "c" and the one above it as "parent". */
    private static final String AS_CUSTOMERS_SEE_THEM =
            " ORDER BY coalesce(parent.position, c.position), coalesce(parent.id, c.id), parent.id IS NOT NULL, c.position";

    private final JdbcClient jdbcClient;

    public JdbcCategoryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Category> findAll() {
        return jdbcClient.sql("""
                        SELECT c.id, c.slug, c.name, c.parent_id
                        FROM categories c LEFT JOIN categories parent ON parent.id = c.parent_id
                        """ + AS_CUSTOMERS_SEE_THEM).query(Category.class).list();
    }

    @Override
    public Optional<Category> findById(UUID id) {
        return jdbcClient
                .sql("SELECT id, slug, name, parent_id FROM categories WHERE id = :id")
                .param("id", id)
                .query(Category.class)
                .optional();
    }

    @Override
    public List<Usage> findAllWithProducts() {
        return jdbcClient
                .sql("""
                        SELECT c.id, c.slug, c.name, c.parent_id, count(p.id) AS products
                        FROM categories c
                        LEFT JOIN categories parent ON parent.id = c.parent_id
                        LEFT JOIN products p ON p.category_id = c.id AND p.deleted_at IS NULL
                        GROUP BY c.id, parent.id
                        """ + AS_CUSTOMERS_SEE_THEM)
                .query((rs, rowNum) -> new Usage(
                        new Category(
                                rs.getObject("id", UUID.class),
                                rs.getString("slug"),
                                rs.getString("name"),
                                rs.getObject("parent_id", UUID.class)),
                        rs.getLong("products")))
                .list();
    }

    @Override
    public void lock() {
        // Sellers can still put products into them
        jdbcClient
                .sql("SELECT id FROM categories ORDER BY id FOR NO KEY UPDATE")
                .query(UUID.class)
                .list();
    }

    @Override
    public boolean insert(Category category) {
        return jdbcClient
                        .sql("""
                        INSERT INTO categories (id, slug, name, parent_id, position)
                        SELECT :id, :slug, :name, CAST(:parentId AS UUID), coalesce(max(position), 0) + 1 FROM categories
                        ON CONFLICT (slug) DO NOTHING
                        """)
                        .param("id", category.id())
                        .param("slug", category.slug())
                        .param("name", category.name())
                        .param("parentId", category.parentId())
                        .update()
                == 1;
    }

    @Override
    public void rename(UUID id, String name) {
        jdbcClient
                .sql("UPDATE categories SET name = :name WHERE id = :id")
                .param("name", name)
                .param("id", id)
                .update();
    }

    @Override
    public void move(UUID id, UUID parentId) {
        jdbcClient
                .sql("UPDATE categories SET parent_id = CAST(:parentId AS UUID) WHERE id = :id")
                .param("parentId", parentId)
                .param("id", id)
                .update();
    }

    @Override
    public void reorder(List<UUID> ids) {
        jdbcClient
                .sql("UPDATE categories SET position = array_position(CAST(:ids AS UUID[]), id)")
                .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
                .update();
    }

    @Override
    public void delete(UUID id, UUID moveProductsTo, Instant now) {
        // Nobody can put a product into it from here on
        jdbcClient
                .sql("SELECT id FROM categories WHERE id = :id FOR UPDATE")
                .param("id", id)
                .query(UUID.class)
                .list();
        jdbcClient
                .sql("UPDATE products SET category_id = :target, updated_at = :now WHERE category_id = :id")
                .param("target", moveProductsTo)
                .param("now", JdbcTimestamps.toUtc(now))
                .param("id", id)
                .update();
        jdbcClient.sql("DELETE FROM categories WHERE id = :id").param("id", id).update();
    }
}
