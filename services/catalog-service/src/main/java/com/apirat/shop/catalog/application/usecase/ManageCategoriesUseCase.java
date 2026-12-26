package com.apirat.shop.catalog.application.usecase;

import com.apirat.shop.catalog.application.port.CategoryRepository;
import com.apirat.shop.catalog.domain.exception.BusinessConflictException;
import com.apirat.shop.catalog.domain.exception.ResourceNotFoundException;
import com.apirat.shop.catalog.domain.model.Category;
import com.apirat.shop.support.port.AdminActionLog;
import com.apirat.shop.support.port.AdminActionLog.Admin;
import com.apirat.shop.support.port.AdminActionLog.Target;
import com.apirat.shop.support.port.TransactionRunner;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

/**
 * Admins decide which categories sellers and customers choose from. The slug never changes, because it is in addresses
 * that customers keep.
 */
public class ManageCategoriesUseCase {

    private final CategoryRepository categories;
    private final AdminActionLog actions;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ManageCategoriesUseCase(
            CategoryRepository categories, AdminActionLog actions, TransactionRunner transactions, Clock clock) {
        this.categories = categories;
        this.actions = actions;
        this.transactions = transactions;
        this.clock = clock;
    }

    public List<CategoryRepository.Usage> list() {
        return categories.findAllWithProducts();
    }

    /** {@code parentId} is null for a main category. */
    public Category create(String slug, String name, UUID parentId, Admin admin) {
        Category category = new Category(UUID.randomUUID(), slug, name, parentId);
        return transactions.inTransaction(() -> {
            categories.lock();
            requireMain(parentId);
            if (!categories.insert(category)) {
                throw new BusinessConflictException("category-slug-taken", "Another category has this slug");
            }
            actions.append(admin, "CATEGORY_CREATED", target(category), null, Instant.now(clock));
            return category;
        });
    }

    public void rename(UUID id, String name, Admin admin) {
        transactions.inTransaction(() -> {
            Category category = require(id);
            categories.rename(id, name);
            actions.append(admin, "CATEGORY_RENAMED", target(category), "→ " + name, Instant.now(clock));
            return null;
        });
    }

    /** Below another category, or with null to the main ones. Its products go with it. */
    public void move(UUID id, UUID parentId, Admin admin) {
        transactions.inTransaction(() -> {
            categories.lock();
            Category category = require(id);
            if (parentId != null) {
                if (id.equals(parentId) || hasCategoriesBelow(id)) {
                    throw new BusinessConflictException(
                            "category-levels", "A category with others below it cannot be below another one");
                }
                requireMain(parentId);
            }
            categories.move(id, parentId);
            String where = parentId == null ? "–" : require(parentId).name();
            actions.append(admin, "CATEGORY_MOVED", target(category), "→ " + where, Instant.now(clock));
            return null;
        });
    }

    /** Not in the history: it takes nothing away from anybody. */
    public void reorder(List<UUID> ids) {
        transactions.inTransaction(() -> {
            List<UUID> known = categories.findAll().stream().map(Category::id).toList();
            if (ids.size() != known.size() || !new HashSet<>(ids).equals(new HashSet<>(known))) {
                throw new BusinessConflictException("categories-changed", "The list does not name every category once");
            }
            categories.reorder(ids);
            return null;
        });
    }

    /** Every product needs a category, so the products move to another one. */
    public void delete(UUID id, UUID moveProductsTo, Admin admin, String reason) {
        if (id.equals(moveProductsTo)) {
            throw new BusinessConflictException("category-target", "Products must move to another category");
        }
        transactions.inTransaction(() -> {
            Instant now = Instant.now(clock);
            categories.lock();
            Category category = require(id);
            if (hasCategoriesBelow(id)) {
                throw new BusinessConflictException("category-not-empty", "Others are still below this category");
            }
            require(moveProductsTo);
            categories.delete(id, moveProductsTo, now);
            actions.append(admin, "CATEGORY_DELETED", target(category), reason, now);
            return null;
        });
    }

    private boolean hasCategoriesBelow(UUID id) {
        return categories.findAll().stream().anyMatch(other -> id.equals(other.parentId()));
    }

    /** Nothing to check for null: there is nothing above a main category. */
    private void requireMain(UUID parentId) {
        if (parentId != null && require(parentId).parentId() != null) {
            throw new BusinessConflictException("category-levels", "There are only two levels of categories");
        }
    }

    private Category require(UUID id) {
        return categories.findById(id).orElseThrow(() -> new ResourceNotFoundException("Category not found"));
    }

    private static Target target(Category category) {
        return new Target(category.id(), category.name());
    }
}
