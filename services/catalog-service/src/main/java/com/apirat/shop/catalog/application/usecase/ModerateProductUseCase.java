package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.ProductRepository;
import com.apirat.shop.catalog.application.port.ProductSearch;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Product;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Admin product moderation: block, unblock and soft-delete.
 */
public class ModerateProductUseCase {

    private final ProductRepository products;
    private final ProductSearch productSearch;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ModerateProductUseCase(
            ProductRepository products,
            ProductSearch productSearch,
            AdminActionLog actions,
            TransactionRunner transactions,
            Clock clock) {
        this.products = products;
        this.productSearch = productSearch;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public ProductSearch.Page list(String text, Boolean blocked, int page, int size) {
        return productSearch.search(ProductSearch.Criteria.managed(text, null, blocked, page, size));
    }

    /** {@code reason} is null when a product is unblocked. */
    public void setBlocked(UUID productId, boolean blocked, Admin admin, String reason) {
        change(
                productId,
                admin,
                blocked ? "PRODUCT_BLOCKED" : "PRODUCT_UNBLOCKED",
                reason,
                now -> products.setBlocked(productId, blocked, now));
    }

    public void delete(UUID productId, Admin admin, String reason) {
        change(productId, admin, "PRODUCT_DELETED", reason, now -> products.softDelete(productId, now));
    }

    private void change(UUID productId, Admin admin, String action, String reason, Predicate<Instant> change) {
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            Product product =
                    products.findById(productId).orElseThrow(() -> new ResourceNotFoundException("Product not found"));
            if (!change.test(now)) {
                throw new ResourceNotFoundException("Product not found");
            }
            actions.append(admin, action, new Target(productId, product.name()), reason, now);
            return null;
        });
    }
}
