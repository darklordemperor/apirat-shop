package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Category;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CategoryRepository {

    /** In the order customers see them: every main category, followed by those below it. */
    List<Category> findAll();

    Optional<Category> findById(UUID id);

    List<Usage> findAllWithProducts();

    /** Until the end of the transaction nobody else changes how the categories belong together. */
    void lock();

    /** Puts it last. Returns false when the slug is taken. */
    boolean insert(Category category);

    void rename(UUID id, String name);

    /** {@code parentId} is null to make it a main category. */
    void move(UUID id, UUID parentId);

    /** The ids are those of all categories, in their new order. */
    void reorder(List<UUID> ids);

    /** Moves the products of a category, deleted ones too, and then deletes it. */
    void delete(UUID id, UUID moveProductsTo, Instant now);

    /** {@code products} leaves out deleted ones, and those of the categories below. */
    record Usage(Category category, long products) {}
}
