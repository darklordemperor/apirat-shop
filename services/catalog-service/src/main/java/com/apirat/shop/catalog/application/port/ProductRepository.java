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

    /** {@code publishAt} is null when it stays hidden until the seller shows it. */
    void hide(UUID id, Instant publishAt, Instant now);

    /** Shows a hidden product. Returns whether it was a draft, which counts as new from now on. */
    boolean publish(UUID id, Instant now);

    /** Shows the products whose time has come. */
    List<Published> publishDue(Instant now);

    /** Brings the stored prices up to date for sales that started or ended. */
    List<PriceChange> applyStartedAndEndedSales();

    /** Ignores news that is older than what is already known. */
    void saveSaleClaims(UUID id, Instant saleStartsAt, int claimed, long revision);

    /**
     * Ignores news that is older than what is already known. {@code availableVariants} is null when only the product as a
     * whole is known. Returns whether the product was sold out until now and is not any more.
     */
    boolean setInStock(UUID id, boolean inStock, List<UUID> availableVariants, Instant changedAt);

    boolean softDelete(UUID id, Instant deletedAt);

    record PriceChange(UUID productId, boolean cheaper) {}

    record Published(UUID productId, boolean wasDraft) {}
}
