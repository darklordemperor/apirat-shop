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

    private final JdbcClient jdbcClient;

    public JdbcCategoryRepository(JdbcClient jdbcClient) {
        this.jdbcClient = jdbcClient;
    }

    @Override
    public List<Category> findAll() {
        return jdbcClient
                .sql("SELECT id, slug, name FROM categories ORDER BY position")
                .query(Category.class)
                .list();
    }

    @Override
    public Optional<Category> findById(UUID id) {
        return jdbcClient
                .sql("SELECT id, slug, name FROM categories WHERE id = :id")
                .param("id", id)
                .query(Category.class)
                .optional();
    }

    @Override
    public List<Usage> findAllWithProducts() {
        return jdbcClient
                .sql("""
                        SELECT c.id, c.slug, c.name, count(p.id) AS products
                        FROM categories c LEFT JOIN products p ON p.category_id = c.id AND p.deleted_at IS NULL
                        GROUP BY c.id
                        ORDER BY c.position
                        """)
                .query((rs, rowNum) -> new Usage(
                        new Category(rs.getObject("id", UUID.class), rs.getString("slug"), rs.getString("name")),
                        rs.getLong("products")))
                .list();
    }

    @Override
    public boolean insert(Category category) {
        return jdbcClient
                        .sql("""
                        INSERT INTO categories (id, slug, name, position)
                        SELECT :id, :slug, :name, coalesce(max(position), 0) + 1 FROM categories
                        ON CONFLICT (slug) DO NOTHING
                        """)
                        .param("id", category.id())
                        .param("slug", category.slug())
                        .param("name", category.name())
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
