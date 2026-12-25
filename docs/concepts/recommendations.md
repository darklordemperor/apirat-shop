# Why do related products appear together?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Storefront and catalog

A shopper looking at one item may want goods its buyers also purchased. The catalog derives candidates from purchase history and category.

```mermaid
flowchart TD
    A["Purchase history"] --> B["Rank candidates"]
    B --> C["Filter current offers"]
```

## How it works

[JdbcRecommendationReader.java · L30–42](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/infrastructure/persistence/JdbcRecommendationReader.java#L30-L42)

```java
WITH customers AS (
    SELECT customer_keycloak_sub FROM purchases
    WHERE product_id = :productId ORDER BY completed_at DESC LIMIT :compared
), also_bought AS (
    SELECT product_id, count(*) AS buyers
    FROM purchases JOIN customers USING (customer_keycloak_sub)
    GROUP BY product_id HAVING count(*) >= :minBuyers
)
SELECT p.id
FROM products p JOIN shops s ON s.id = p.shop_id LEFT JOIN also_bought b ON b.product_id = p.id
WHERE p.id <> :productId
  AND (b.buyers IS NOT NULL
       OR p.category_id = (SELECT category_id FROM products WHERE id = :productId))
```

The query identifies recent buyers and counts related purchases. The use case sends candidate IDs through the offered-products lookup before showing them.

[RecommendProductsUseCase.java · L22–29](../../services/catalog-service/src/main/java/com/apirat/shop/catalog/application/usecase/RecommendProductsUseCase.java#L22-L29)

```java
public List<Summary> similarTo(UUID productId) {
    return productSearch.findOffered(recommendations.findSimilar(productId, LIMIT));
}

/** Those of the given products that can be bought, in the same order. */
public List<Summary> offeredOf(List<UUID> productIds) {
    return productSearch.findOffered(productIds);
}
```

## Failure and limits

Sparse histories give little evidence. Filtering can shorten the list, and a recommendation never reserves stock.

## How to check

Inspect the category condition and LIMIT constant. Compare similarTo with offeredOf to see which path chooses candidate IDs.

Related · [What makes two sizes separate things to buy?](variants.md)

---

Previous · [Will my comparison follow me to another computer?](comparison.md) · Next · [How does following a shop differ from saving an item?](saved-interests.md)
