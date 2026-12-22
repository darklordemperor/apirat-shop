package com.apirat.shop.catalog.infrastructure.persistence;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.domain.model.Category;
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
        return jdbcClient.sql("SELECT id, slug, name FROM categories ORDER BY position")
                .query(Category.class)
                .list();
    }

    @Override
    public Optional<Category> findById(UUID id) {
        return jdbcClient.sql("SELECT id, slug, name FROM categories WHERE id = :id")
                .param("id", id)
                .query(Category.class)
                .optional();
    }
}
