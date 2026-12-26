# What happens to products if an admin removes a category?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

Every item needs a category. Before removing one the administrator must select a different destination for the existing products.

```mermaid
flowchart TD
    A["Choose another category"] --> B["Verify both IDs"]
    B --> C["Move products and log deletion"]
```

## How it works

[ManageCategoriesUseCase.java · L83–91](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ManageCategoriesUseCase.java#L83-L91)

```java
public void reorder(List<UUID> ids) {
    transactions.inTransaction(() -> {
        List<UUID> known = categories.findAll().stream().map(Category::id).toList();
        if (ids.size() != known.size() || !new HashSet<>(ids).equals(new HashSet<>(known))) {
            throw new BusinessConflictException("categories-changed", "The list does not name every category once");
        }
        categories.reorder(ids);
        return null;
    });
```

Categories have two levels: a main category (`parentId` is null) and those below it. Searching in a main category also finds what is in the ones below. Every change of the levels first locks the categories, so that two administrators cannot build a third level together.

Reordering validates the complete ID set. Deletion refuses a category that still has others below it, checks both categories, moves through the repository and appends an audit entry within the transaction.

[ManageCategoriesUseCase.java · L95–109](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ManageCategoriesUseCase.java#L95-L109)

```java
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
```

## Failure and limits

A stale reorder can fail if another admin changed the set. The reorder method itself has no audit append, so deletion evidence should not be generalized to all changes.

## How to check

Compare [CategoryManagementIntegrationTest](../../services/catalog-service/src/test/java/com/apirat/shop/catalog/CategoryManagementIntegrationTest.java) with the calls to actions.append in the use case. Check the same-target rejection, the destination lookup and `categoriesHaveTwoLevels`.

Related · [How does following a shop differ from saving an item?](saved-interests.md)

---

Previous · [What if two staff members edit the same product?](product-versions.md) · Next · [Can one bad CSV product stop a whole upload?](catalog-import.md)
