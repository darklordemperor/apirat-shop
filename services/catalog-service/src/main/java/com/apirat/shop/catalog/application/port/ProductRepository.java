package com.apirat.shop.catalog.application.port;

import com.apirat.shop.catalog.domain.model.Product;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Soft-deleted products are never returned or modified.
 */
public interface ProductRepository {

    Optional<Product> findById(UUID id);

    Optional<Product> findBySlug(String slug);

    /** Every product of a shop, newest first. */
    List<Product> findByShop(UUID shopId);

    /** The product of a shop that has a variant with this SKU. */
    Optional<UUID> findIdBySku(UUID shopId, String sku);

    /**
     * @throws com.apirat.shop.catalog.domain.exception.BusinessConflictException
     *         when a SKU is already used by another product of the shop
     */
    void insert(Product product);

    /** Saves a revised product. Returns false when it was changed or deleted since it was loaded. */
    boolean update(Product revised);

    boolean setBlocked(UUID id, boolean blocked, Instant updatedAt);

    boolean setHidden(UUID id, boolean hidden, Instant updatedAt);

    /** Brings the stored prices up to date for sales that started or ended. */
    List<PriceChange> applyStartedAndEndedSales();

    /**
     * Ignores news that is older than what is already known. Returns whether the product was sold out until now
     * and is not any more.
     */
    void saveSaleClaims(UUID id, Instant saleStartsAt, int claimed, long revision);

    boolean setInStock(UUID id, boolean inStock, Instant changedAt);

    boolean softDelete(UUID id, Instant deletedAt);

    record PriceChange(UUID productId, boolean cheaper) {
    }
}
