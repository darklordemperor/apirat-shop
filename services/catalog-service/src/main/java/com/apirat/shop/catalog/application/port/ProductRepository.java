package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Product;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Soft-deleted products are never returned or modified.
 */
public interface ProductRepository {

    Optional<Product> findById(UUID id);

    Optional<Product> findBySlug(String slug);

    /**
     * @throws com.apirat.shop.catalog.domain.exception.BusinessConflictException
     *         when a SKU is already used by another product of the shop
     */
    void insert(Product product);

    /** Saves a revised product. Returns false when it was changed or deleted since it was loaded. */
    boolean update(Product revised);

    boolean setBlocked(UUID id, boolean blocked, Instant updatedAt);

    boolean setHidden(UUID id, boolean hidden, Instant updatedAt);

    /** Brings the stored prices up to date for sales that started or ended. Returns for how many products. */
    int applyStartedAndEndedSales();

    /** Ignores news that is older than what is already known. */
    void setInStock(UUID id, boolean inStock, Instant changedAt);

    boolean softDelete(UUID id, Instant deletedAt);
}
