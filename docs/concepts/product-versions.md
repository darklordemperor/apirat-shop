# What if two staff members edit the same product?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

One staff member changes the price while another edits a description on an older form. Optimistic concurrency lets them edit independently but checks the version at save time.

```mermaid
flowchart TD
    A["Editor submits saved version"] --> B{"Still current?"}
    B -->|Yes| C["Conditional SQL update"]
    B -->|No| D["Reload the product"]
    C -->|Lost race| D
```

## How it works

[ManageSellerCatalogUseCase.java · L199–210](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/ManageSellerCatalogUseCase.java#L199-L210)

```java
            Shop shop = requireActiveShop(sellerSub);
            Product current = requireOwnedProduct(shop, productId);
            requireCategory(draft.categoryId());
            Preorder.check(draft.preorderShipsOn(), current.preorderShipsOn(),
                    LocalDate.now(clock.withZone(Holiday.ZONE)));
            Instant now = Instant.now(clock);
            Product revised = current.revise(draft, now);
            if (current.version() != expectedVersion || !products.update(revised)) {
                throw new BusinessConflictException(
                        "product-changed", "Product was changed by someone else. Reload and try again.");
            }
            publishNewVariants(shop, revised, revised.variantsAddedSince(current), openingStock, now);
```

The service confirms ownership and category before comparing versions. A concurrent save can still land between reading the row and updating it. The database therefore repeats the condition at write time.

[JdbcProductRepository.java · L125–132](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcProductRepository.java#L125-L132)

```java
                               sale_claimed = CASE WHEN sale_starts_at = :saleStartsAt THEN sale_claimed ELSE 0 END,
                               sale_claim_revision =
                                   CASE WHEN sale_starts_at = :saleStartsAt THEN sale_claim_revision ELSE 0 END,
                               sale_running = :saleRunning, weight_grams = :weightGrams,
                               preorder_ships_on = CAST(:preorderShipsOn AS DATE), version = :version,
                               updated_at = :updatedAt
                         WHERE id = :id AND version = :version - 1 AND deleted_at IS NULL
                        """)
```

## Failure and limits

A mismatch produces `product-changed`. Reload the latest listing and reapply the intended edits. Changes to inventory use a separate expected quantity and a locked stock row.

## How to check

Compare the [editor payload](../../frontend/src/app/core/api/seller-api.ts#L73-L77) with the [stock payload](../../frontend/src/app/core/api/seller-api.ts#L123-L127). Only the former sends a product version. Look for both the Java comparison and the SQL predicate before concluding a stale edit is rejected.

Related · [Stock locks](stock-locks.md)

---

Previous · [What makes two sizes separate things to buy?](variants.md) · Next · [What happens to products if an admin removes a category?](categories.md)
